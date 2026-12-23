import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { startArgumentsOf } from "../src/arguments.ts";

describe("startArgumentsOf", () => {
  it("reads the weave file and the port", () => {
    assert.deepEqual(startArgumentsOf(["--weave", "weave.yaml", "--port", "8080"]), {
      weave: "weave.yaml",
      port: 8080,
    });
  });

  it("lets the system choose the port when none is given", () => {
    assert.deepEqual(startArgumentsOf(["--weave", "weave.yaml"]), { weave: "weave.yaml", port: 0 });
  });

  it("answers a missing weave file with a text", () => {
    assert.match(String(startArgumentsOf([])), /The weave file is missing/);
  });

  it("answers a port out of range with a text", () => {
    assert.match(String(startArgumentsOf(["--weave", "w.yaml", "--port", "70000"])), /from 0 to 65535/);
  });

  it("answers an unknown option with a text", () => {
    assert.match(String(startArgumentsOf(["--weave", "w.yaml", "--colour", "red"])), /Usage/);
  });
});
