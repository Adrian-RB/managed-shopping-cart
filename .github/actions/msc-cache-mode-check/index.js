"use strict";
const expected = process.env.INPUT_EXPECTED;
const actual = process.env.ACTIONS_CACHE_MODE;
if (!["read", "write"].includes(expected) || actual !== expected) {
  console.error("Effective cache mode does not match the required mode; stop.");
  process.exitCode = 1;
} else {
  console.log("Effective cache mode: " + actual);
}
