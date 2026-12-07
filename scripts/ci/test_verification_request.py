import copy
import unittest
from verification_request import authorize, parse, REPO, OWNER, CONNECTOR, WORKFLOW

SOURCE, TRUST, DIGEST = "a"*40, "b"*40, "c"*64
BRANCH = "chat/v01-wp02-google-connection"
PLAN = f"plan {SOURCE} {BRANCH} {TRUST} - 0 0"
EXECUTE = f"execute {SOURCE} {BRANCH} {TRUST} {DIGEST} 12 99"

def comment(cid, body):
    return {"id":cid, "body":body, "user":{"id":OWNER}, "author_association":"OWNER",
            "performed_via_github_app":{"id":CONNECTOR}, "created_at":"time", "updated_at":"time",
            "issue_url":f"https://api.github.com/repos/{REPO}/issues/1"}

class RequestTests(unittest.TestCase):
    def setUp(self):
        self.env = dict(GITHUB_REPOSITORY=REPO, GITHUB_REF="refs/heads/main",
            GITHUB_WORKFLOW_REF=WORKFLOW, GITHUB_ACTOR_ID=str(OWNER), GITHUB_RUN_ATTEMPT="1",
            GITHUB_SHA=TRUST, GITHUB_WORKFLOW_SHA=TRUST, GITHUB_EVENT_NAME="issue_comment")
        self.c = comment(12, "MSC_VERIFY_V1 " + PLAN + " 11")
        self.approval = comment(11, "MSC_APPROVED_V1 " + PLAN + "\nOwner authorization: Code it")
        self.event = {"action":"created","repository":{"full_name":REPO},
                      "issue":{"number":1,"state":"open"}, "sender":{"id":OWNER},"comment":self.c}
        self.history = [self.approval,self.c]
        self.responses = {
            "/git/ref/heads/main":{"ref":"refs/heads/main","object":{"type":"commit","sha":TRUST}},
            "/git/ref/heads/"+BRANCH:{"ref":"refs/heads/"+BRANCH,"object":{"type":"commit","sha":SOURCE}},
            "/issues/comments/11":self.approval, "/issues/comments/12":self.c,
            "/issues/1/comments?per_page=100&page=1":self.history}
    def get(self,path):
        return self.responses[path]
    def call(self):
        return authorize(self.event,self.env,self.get)
    def test_plan(self):
        self.assertEqual(self.call(),(SOURCE,""))
    def test_wrong_sender(self):
        self.event["sender"]["id"]=4
        with self.assertRaises(ValueError): self.call()
    def test_wrong_issue(self):
        self.event["issue"]["number"]=2
        with self.assertRaises(ValueError): self.call()
    def test_replay(self):
        self.env["GITHUB_RUN_ATTEMPT"]="2"
        with self.assertRaises(ValueError): self.call()
    def test_missing_approval(self):
        self.approval["body"]="unrelated"
        with self.assertRaises(ValueError): self.call()
    def test_stale_ref(self):
        self.responses["/git/ref/heads/"+BRANCH]["object"]["sha"]="d"*40
        with self.assertRaises(ValueError): self.call()
    def test_duplicate(self):
        self.history.insert(1,comment(10,"MSC_VERIFY_V1 "+PLAN+" 11"))
        with self.assertRaises(ValueError): self.call()
    def test_malformed(self):
        for body in ("MSC_VERIFY_V1 "+PLAN+" 11\n", "MSC_VERIFY_V1 "+PLAN.replace(BRANCH,"chat/../main")+" 11", "MSC_VERIFY_V1 "+PLAN.replace("plan","execute",1)+" 11"):
            with self.assertRaises(ValueError): parse(body)
    def test_execute(self):
        approval=comment(13,"MSC_APPROVED_V1 "+EXECUTE+"\nOwner authorization: Code it, inspected plan")
        request=comment(14,"MSC_VERIFY_V1 "+EXECUTE+" 13")
        self.event["comment"]=request
        self.history.extend([approval,request])
        self.responses.update({"/issues/comments/13":approval,"/issues/comments/14":request,
            "/actions/runs/99":{"id":99,"event":"issue_comment","head_sha":TRUST,"status":"completed",
                "conclusion":"success","path":".github/workflows/verify.yml","display_title":"MSC verification request 12"}})
        self.assertEqual(self.call(),(SOURCE,DIGEST))
        self.responses["/actions/runs/99"]["conclusion"]="failure"
        with self.assertRaises(ValueError): self.call()
    def test_manual(self):
        self.env.update(GITHUB_EVENT_NAME="workflow_dispatch",MANUAL_SOURCE=SOURCE,MANUAL_DIGEST="")
        self.assertEqual(self.call(),(SOURCE,""))
    def test_no_shell_injection(self):
        with self.assertRaises(ValueError): parse("MSC_VERIFY_V1 "+PLAN+" 11;echo hi")

if __name__=="__main__":
    unittest.main()
