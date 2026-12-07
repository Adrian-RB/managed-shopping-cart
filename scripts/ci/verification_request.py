#!/usr/bin/env python3
"""Main-only V1 request validator. No candidate code or signing credentials here."""
import json
import os
import re
import urllib.parse
import urllib.request

REPO = "Adrian-RB/managed-shopping-cart"
OWNER = 103681480
CONNECTOR = 1144995
ISSUE = 1
WORKFLOW = REPO + "/.github/workflows/verify.yml@refs/heads/main"
SHA = r"[0-9a-f]{40}"
DIGEST = r"[0-9a-f]{64}"
NUMBER = r"[1-9][0-9]{0,19}"
BRANCH = r"(?:main|(?:chat|codex)/[A-Za-z0-9][A-Za-z0-9._/-]{0,119})"
FIELDS = rf"(plan|execute) ({SHA}) ({BRANCH}) ({SHA}) (-|{DIGEST}) (0|{NUMBER}) (0|{NUMBER})"
COMMAND = re.compile(rf"MSC_VERIFY_V1 ({FIELDS}) ({NUMBER})", re.ASCII)


def require(condition, message):
    if not condition:
        raise ValueError(message)


def parse(body):
    m = COMMAND.fullmatch(body or "")
    require(m is not None, "Malformed request")
    fields, mode, source, branch, trust, digest, prior, run, approval = m.groups()
    require(".." not in branch and all(p and not p.startswith(".") and
            not p.endswith((".", ".lock")) for p in branch.split("/")), "Unsafe branch")
    require((mode == "plan" and (digest, prior, run) == ("-", "0", "0")) or
            (mode == "execute" and digest != "-" and prior != "0" and run != "0"),
            "Execution requires approved digest and prior plan evidence")
    return fields, mode, source, branch, trust, digest, int(prior), int(run), int(approval)


def author(comment):
    app = comment.get("performed_via_github_app") or {}
    return (comment.get("user", {}).get("id") == OWNER and
            comment.get("author_association") == "OWNER" and
            app.get("id") in (None, CONNECTOR) and
            isinstance(comment.get("created_at"), str) and
            comment["created_at"] == comment.get("updated_at"))


def on_issue(comment):
    return comment.get("issue_url") == f"https://api.github.com/repos/{REPO}/issues/{ISSUE}"


def live_ref(get, branch):
    name = "refs/heads/" + branch
    ref = get("/git/ref/heads/" + urllib.parse.quote(branch, safe="/"))
    require(ref.get("ref") == name and ref.get("object", {}).get("type") == "commit",
            "Missing branch ref")
    return ref["object"]["sha"]


def authorize(event, env, get):
    require(env.get("GITHUB_REPOSITORY") == REPO and
            env.get("GITHUB_REF") == "refs/heads/main" and
            env.get("GITHUB_WORKFLOW_REF") == WORKFLOW and
            env.get("GITHUB_ACTOR_ID") == str(OWNER) and
            env.get("GITHUB_RUN_ATTEMPT") == "1", "Untrusted workflow, actor or replay")
    trust = env.get("GITHUB_SHA")
    require(re.fullmatch(SHA, trust or "") and env.get("GITHUB_WORKFLOW_SHA") == trust and
            live_ref(get, "main") == trust, "Stale or untrusted main")
    if env.get("GITHUB_EVENT_NAME") == "workflow_dispatch":
        source, digest = env.get("MANUAL_SOURCE", ""), env.get("MANUAL_DIGEST", "")
        require(re.fullmatch(SHA, source) and (not digest or re.fullmatch(DIGEST, digest)),
                "Invalid manual inputs")
        return source, digest
    issue, c = event.get("issue", {}), event.get("comment", {})
    require(env.get("GITHUB_EVENT_NAME") == "issue_comment" and event.get("action") == "created"
            and event.get("repository", {}).get("full_name") == REPO
            and issue.get("number") == ISSUE and issue.get("state") == "open"
            and "pull_request" not in issue and event.get("sender", {}).get("id") == OWNER,
            "Wrong event, repository, issue or sender")
    cid = c.get("id")
    require(type(cid) is int and cid > 0 and author(c), "Invalid comment")
    fields, mode, source, branch, requested_trust, digest, prior, run, approval = parse(c.get("body"))
    require(requested_trust == trust and live_ref(get, branch) == source,
            "Stale source or workflow revision")
    live = get(f"/issues/comments/{cid}")
    require(live.get("id") == cid and author(live) and on_issue(live)
            and live.get("body") == c.get("body") and live.get("created_at") == c.get("created_at"),
            "Changed or missing request")
    require(approval < cid, "Approval must precede request")
    record = get(f"/issues/comments/{approval}")
    lines = (record.get("body") or "").splitlines()
    require(record.get("id") == approval and author(record) and on_issue(record)
            and len(lines) == 2 and lines[0] == "MSC_APPROVED_V1 " + fields
            and lines[1].startswith("Owner authorization: ") and len(lines[1]) > 21,
            "Missing matching separately recorded owner authorization")
    # The connector may record actual chat authorization; neither its identity nor
    # the existence of a comment independently grants owner authority.
    seen = False
    prior_plan = False
    for page in range(1, 101):
        items = get(f"/issues/{ISSUE}/comments?per_page=100&page={page}")
        require(isinstance(items, list), "Incomplete request history")
        for item in items:
            iid = item.get("id")
            if iid == cid:
                seen = True
            if type(iid) is not int or iid >= cid or not author(item):
                continue
            try:
                p = parse(item.get("body"))
            except ValueError:
                continue
            require(p[8] != approval, "Approval already used")
            if mode == "execute":
                require(not (p[1] == "execute" and p[6] == prior), "Plan already requested")
                if iid == prior:
                    prior_plan = p[1] == "plan" and p[2:5] == (source, branch, trust)
        if len(items) < 100:
            break
    else:
        raise ValueError("Request history exceeds inspection bound")
    require(seen, "Current comment absent from history")
    if mode == "execute":
        require(prior_plan, "Matching prior plan comment absent")
        evidence = get(f"/actions/runs/{run}")
        require(evidence.get("id") == run and evidence.get("event") == "issue_comment"
                and evidence.get("head_sha") == trust and evidence.get("status") == "completed"
                and evidence.get("conclusion") == "success"
                and evidence.get("path") == ".github/workflows/verify.yml"
                and evidence.get("display_title") == f"MSC verification request {prior}",
                "Prior plan run not verified")
    return source, "" if digest == "-" else digest


def api_get(path):
    req = urllib.request.Request("https://api.github.com/repos/" + REPO + path,
        headers={"Authorization": "Bearer " + os.environ["REQUEST_TOKEN"],
                 "Accept": "application/vnd.github+json", "User-Agent": "MSC-CI"})
    with urllib.request.urlopen(req, timeout=20) as response:
        return json.load(response)


def main():
    with open(os.environ["GITHUB_EVENT_PATH"], encoding="utf-8") as stream:
        event = json.load(stream)
    source, digest = authorize(event, os.environ, api_get)
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as stream:
        stream.write(f"source={source}\ndigest={digest}\n")
    print("Validated exact V1 request:", source, "execute" if digest else "plan-only")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, OSError, TypeError) as error:
        raise SystemExit("Verification request blocked: " + str(error))
