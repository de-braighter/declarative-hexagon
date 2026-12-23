import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { startArgumentsOf } from "../src/arguments.ts";

/** Any file that exists stands in for a weave file, since the start does not read it yet. */
const WEAVE = fileURLToPath(import.meta.url);

describe("startArgumentsOf", () => {
  it("reads the weave file and the port", () => {
    assert.deepEqual(startArgumentsOf(["--weave", WEAVE, "--port", "8080"]), {
      weave: WEAVE,
      port: 8080,
    });
  });

  it("lets the system choose the port when none is given", () => {
    assert.deepEqual(startArgumentsOf(["--weave", WEAVE]), { weave: WEAVE, port: 0 });
  });

  it("answers a missing weave file with a text", () => {
    assert.match(String(startArgumentsOf([])), /The weave file is missing/);
  });

  it("answers a weave file that does not exist with a text", () => {
    assert.match(String(startArgumentsOf(["--weave", "missing.yaml"])), /does not exist/);
  });

  it("answers a port that is not only digits with a text", () => {
    assert.match(String(startArgumentsOf(["--weave", WEAVE, "--port", "1e3"])), /whole number/);
  });

  it("answers a port out of range with a text", () => {
    assert.match(String(startArgumentsOf(["--weave", WEAVE, "--port", "70000"])), /from 0 to 65535/);
  });

  it("answers an unknown option with a text", () => {
    assert.match(String(startArgumentsOf(["--weave", WEAVE, "--colour", "red"])), /Usage/);
  });
});
