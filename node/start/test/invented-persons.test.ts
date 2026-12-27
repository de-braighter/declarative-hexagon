import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { Problem } from "@de-braighter/hexagon-flow";
import type { Request } from "@de-braighter/hexagon-rest";
import { inventedPersonsOf } from "../src/invented-persons.ts";

const NAME = '<b>"Zoë" & Co';
const BAD_REQUEST = 400;

const requestOf = (method: string, path: string, query?: string, cookie?: string): Request => ({
  method,
  path,
  ...(query === undefined ? {} : { query }),
  headers: new Map(cookie === undefined ? [] : [["cookie", cookie]]),
  body: new Uint8Array(),
});

const keyOf = (start: string): string => start.split("?")[1] ?? "";

const cookieOfAnswer = (headers: Readonly<Record<string, string>>): string =>
  (headers["Set-Cookie"] ?? "").split(";")[0] ?? "";

/** As ExpensesTest.aNameIsShownAsText of the Java build. */
describe("inventedPersonsOf", () => {
  it("shows a name as text and finds the person by it", async () => {
    const { signIn, start } = inventedPersonsOf(new Map([[NAME, new Set<string>()]]));
    const withKey = cookieOfAnswer(
      (await signIn.answerOf(requestOf("GET", "/sign-in", keyOf(start)))).headers,
    );
    const asked = requestOf("GET", "/sign-in", undefined, withKey);
    assert.ok(
      (await signIn.answerOf(asked)).html?.includes("<button>&lt;b>&quot;Zoë&quot; &amp; Co</button>"),
    );
    assert.equal(await signIn.personOf(asked), undefined);
    const query = `${keyOf(start)}&person=${encodeURIComponent(NAME)}`;
    const chosen = cookieOfAnswer((await signIn.answerOf(requestOf("POST", "/sign-in", query))).headers);
    const person = await signIn.personOf(requestOf("GET", "/", undefined, chosen));
    assert.equal(person?.name, NAME);
  });

  it("refuses a cookie that is not encoded as a URL", async () => {
    const { signIn, start } = inventedPersonsOf(new Map([["Lea", new Set(["LEAD"])]]));
    const withKey = cookieOfAnswer(
      (await signIn.answerOf(requestOf("GET", "/sign-in", keyOf(start)))).headers,
    );
    const broken = `${withKey.split("=")[0]}=%zz`;
    assert.throws(
      () => signIn.personOf(requestOf("GET", "/", undefined, broken)),
      (error: unknown) => error instanceof Problem && error.status === BAD_REQUEST,
    );
  });
});
