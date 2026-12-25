import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { startArgumentsOf } from "../src/arguments.ts";

/** Any file that exists stands in for a weave file, since the start does not read it yet. */
const WEAVE = fileURLToPath(import.meta.url);

describe("startArgumentsOf", () => {
  it("lets agents in at /mcp when --mcp is given", () => {
    assert.deepEqual(startArgumentsOf(["--weave", WEAVE, "--mcp"]), {
      weave: WEAVE,
      port: 0,
      broker: "memory",
      code: [],
      mcp: true,
    });
  });

  it("reads the weave file and the port", () => {
    assert.deepEqual(startArgumentsOf(["--weave", WEAVE, "--port", "8080"]), {
      weave: WEAVE,
      port: 8080,
      broker: "memory",
      code: [],
      mcp: false,
    });
  });

  it("takes the broker of a test that started the process", () => {
    assert.deepEqual(startArgumentsOf(["--weave", WEAVE, "--broker", "stdio"]), {
      weave: WEAVE,
      port: 0,
      broker: "stdio",
      code: [],
      mcp: false,
    });
  });

  it("refuses a broker it does not know", () => {
    assert.match(
      String(startArgumentsOf(["--weave", WEAVE, "--broker", "kafka"])),
      /memory or stdio, not kafka/,
    );
  });

  it("lets the system choose the port when none is given", () => {
    assert.deepEqual(startArgumentsOf(["--weave", WEAVE]), {
      weave: WEAVE,
      port: 0,
      broker: "memory",
      code: [],
      mcp: false,
    });
  });
});

describe("startArgumentsOf with a mistake", () => {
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

describe("startArgumentsOf with code", () => {
  it("takes the module of the application's handwritten code", () => {
    assert.deepEqual(startArgumentsOf(["--weave", WEAVE, "--code", WEAVE]), {
      weave: WEAVE,
      port: 0,
      broker: "memory",
      code: [WEAVE],
      mcp: false,
    });
  });

  it("takes a module of code for each part that names it", () => {
    const commandLine = ["--weave", WEAVE, "--code", WEAVE, "--code", `lending.library=${WEAVE}`];
    assert.deepEqual(startArgumentsOf(commandLine), {
      weave: WEAVE,
      port: 0,
      broker: "memory",
      code: [WEAVE, `lending.library=${WEAVE}`],
      mcp: false,
    });
  });

  it("answers the code of one part given twice with a text", () => {
    const commandLine = ["--weave", WEAVE, "--code", `desk=${WEAVE}`, "--code", `desk=${WEAVE}`];
    assert.match(String(startArgumentsOf(commandLine)), /The code of the part desk is given twice/);
    assert.match(
      String(startArgumentsOf(["--weave", WEAVE, "--code", WEAVE, "--code", WEAVE])),
      /The code of the weave file is given twice/,
    );
  });

  it("answers a module of code that does not exist with a text", () => {
    assert.match(
      String(startArgumentsOf(["--weave", WEAVE, "--code", "missing.ts"])),
      /The code missing.ts is no file/,
    );
  });
  it("takes the file of the invented persons, and refuses one that is no file", () => {
    assert.deepEqual(startArgumentsOf(["--weave", WEAVE, "--persons", WEAVE]), {
      weave: WEAVE,
      port: 0,
      broker: "memory",
      code: [],
      mcp: false,
      persons: WEAVE,
    });
    const problem = startArgumentsOf(["--weave", WEAVE, "--persons", `${WEAVE}.missing`]);
    assert.ok(typeof problem === "string" && problem.startsWith(`The persons ${WEAVE}.missing are no file.`));
  });
});
