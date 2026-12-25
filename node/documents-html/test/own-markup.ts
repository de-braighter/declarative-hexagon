// What a page may hold: its own elements with its own attributes, each in its own closed form.
import assert from "node:assert/strict";

const ELEMENT =
  /^(html|head|meta|title|style|body|header|main|footer|h[1-6]|p|b|i|img|ul|ol|li|div|table|thead|tbody|tfoot|tr|th|td)$/;

/** Every attribute that the renderer writes, with the form of its value. */
const ATTRIBUTES: readonly RegExp[] = [
  /^lang="[^"<>]*"$/,
  /^charset="utf-8"$/,
  /^name="viewport"$/,
  /^http-equiv="Content-Security-Policy"$/,
  /^content="(width=device-width, initial-scale=1|default-src 'none'; style-src 'unsafe-inline'; img-src data:)"$/,
  /^class="(band|row|page-break|fields|data|is-left|is-center|is-right|is-numeric)"$/,
  /^scope="(row|col)"$/,
  /^alt=""$/,
  /^src="data:image\/(png|jpeg);base64,[A-Za-z0-9+/]*=*"$/,
  /^style="(flex:\d+ 1 0%|width:calc\(\d+mm\/100\))"$/,
];
const TAG = /<\/?([a-z0-9]+)((?: [a-z-]+="[^"]*")*)>/g;
const ATTRIBUTE = /[a-z-]+="[^"]*"/g;

/** Fails unless every `<` of the page opens an own element, and every attribute is one of its own. */
export function assertOwnMarkup(page: string): void {
  assert.ok(page.startsWith("<!doctype html>\n"), "a page starts with its doctype");
  const html = page.replace("<!doctype html>", "");
  const tags = [...html.matchAll(TAG)];
  assert.equal(tags.length, html.split("<").length - 1, "every < opens an element of the page");
  for (const [, name = "", attributes = ""] of tags) {
    assert.match(name, ELEMENT);
    for (const [attribute] of attributes.matchAll(ATTRIBUTE)) {
      assert.ok(
        ATTRIBUTES.some((form) => form.test(attribute)),
        `${attribute} is no attribute of a page`,
      );
    }
  }
  assert.equal(html.split("<style>").length, 2, "a page has one sheet");
  assert.equal(html.split("</style>").length, 2, "nothing ends the sheet early");
  const sheet = html.slice(html.indexOf("<style>"), html.indexOf("</style>"));
  assert.doesNotMatch(sheet, /url\(|@import|:\/\/|expression\(/);
}
