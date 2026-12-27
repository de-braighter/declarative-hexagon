import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { knownPersonOf, knownProgramOf } from "../src/known-person.ts";
import { type NimbusObject, nimbusObjectOf } from "../src/nimbus-json.ts";
import { providerOf } from "../src/provider.ts";
import { UnreadableWayBack, wayBackOf } from "../src/way-back.ts";

const CALLBACK = "http://localhost:8080/sign-in/callback";
const SETTINGS = {
  SIGN_IN_ISSUER: "https://id.example/realms/staff",
  SIGN_IN_CLIENT: "expenses",
  SIGN_IN_SECRET: "secret",
  SIGN_IN_ROLES: "realm_access.roles",
  SIGN_IN_ADDRESS: "https://expenses.example",
};

describe("knownProgramOf", () => {
  it("names the program, tells it from a person of the same name, and gives it the roles of the environment", () => {
    const robot = knownProgramOf("robot", new Map([["robot", new Set(["LEAD"])]]));
    assert.equal(robot.name, "robot");
    assert.equal(robot.id, "program:robot");
    assert.deepEqual([robot.has("LEAD"), robot.has("STAFF")], [true, false]);
  });
});

describe("providerOf", () => {
  it("reads a provider where the environment names one, as Java's Provider", () => {
    assert.equal(providerOf({}), undefined);
    assert.equal(providerOf(SETTINGS)?.address, "https://expenses.example");
    assert.deepEqual(
      providerOf({ ...SETTINGS, SIGN_IN_PROGRAMS: " robot = LEAD ; importer=STAFF,Team Lead\n" })?.programs,
      new Map([
        ["robot", new Set(["LEAD"])],
        ["importer", new Set(["STAFF", "Team Lead"])],
      ]),
    );
    assert.throws(() => providerOf({ SIGN_IN_CLIENT: "expenses" }), /needs SIGN_IN_ISSUER, SIGN_IN_SECRET/);
    assert.throws(
      () => providerOf({ ...SETTINGS, SIGN_IN_ADDRESS: "https://expenses.example/ui" }),
      /must be an address without a path/,
    );
    assert.throws(
      () => providerOf({ ...SETTINGS, SIGN_IN_ISSUER: "http://id.example" }),
      /SIGN_IN_ISSUER must start with https:\/\/, or with http:\/\/localhost to try it/,
    );
  });
});

describe("wayBackOf", () => {
  it("reads the way back as Nimbus reads it", () => {
    assert.deepEqual(wayBackOf(CALLBACK, "code=c&state=%20s%20"), { state: "s", code: "c" });
    assert.deepEqual(wayBackOf(CALLBACK, "state=s&error=access_denied"), {
      state: "s",
      error: "access_denied",
    });
    assert.deepEqual(wayBackOf(CALLBACK, "state=a&state=b&iss=x"), { state: "a", issuer: "x" });
    assert.deepEqual(
      wayBackOf(CALLBACK, "state=a#state=b"),
      { state: "b" },
      "a fragment wins over the query",
    );
    assert.deepEqual(wayBackOf(CALLBACK, undefined), {});
  });

  it("refuses what Nimbus cannot read", () => {
    for (const query of [
      "code=&state=s",
      "state=s&error=a%22b",
      "id_token=abc",
      "access_token=t",
      "a b",
      "state=s&%zz=1",
    ]) {
      assert.throws(() => wayBackOf(CALLBACK, query), UnreadableWayBack, query);
    }
  });
});

const claimsOf = (text: string): NimbusObject => nimbusObjectOf(text);

describe("knownPersonOf", () => {
  it("names a person and finds the roles down a path", () => {
    const person = knownPersonOf(
      claimsOf('{"sub":"4711","preferred_username":"sam","realm_access":{"roles":["STAFF"]}}'),
      "realm_access.roles",
    );
    assert.equal(person.name, "sam");
    assert.equal(person.id, "4711");
    assert.equal(person.has("STAFF"), true);
    assert.equal(knownPersonOf(claimsOf('{"sub":"1","name":" ","roles":"ONE"}'), "roles").has("ONE"), true);
    assert.equal(knownPersonOf(claimsOf('{"sub":"1","name":" "}'), "roles").name, "1");
  });
});
