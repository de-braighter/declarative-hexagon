"""The cases of the files: at whose items the items of a resource lie as files, and what does not fit.

Run it from any folder: it writes the fixtures below fixtures/files/ and their entries of cases.json. The answers
are written by the Java build, as README.md says.
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
FIXTURES = HERE / "fixtures" / "files"
CASES = HERE / "cases.json"
PREFIX = "files: "
PLACE = "    parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]"
FILE = {
    "bill": "{ type: string }",
    "content": "{ type: string, format: byte, writeOnly: true }",
    "type": "{ type: string, enum: [image/png, application/pdf] }",
    "name": "{ type: string }",
    "size": "{ type: integer, readOnly: true }",
    "at": "{ type: string, format: date-time, readOnly: true }",
    "workerId": "{ type: string, readOnly: true }",
}
TYPES = ("image/png", "application/pdf")


def content(name, listed=False, types=()):
    schema = f'{{ $ref: "#/components/schemas/{name}" }}'
    schema = f"{{ type: array, items: {schema} }}" if listed else schema
    more = "".join(f", {media}: {{ schema: {{ type: string, format: binary }} }}" for media in types)
    return f"content: {{ application/json: {{ schema: {schema} }}{more} }}"


def contract(file=None, required="bill, content, type", types=TYPES, more="", tag="", read=True):
    properties = "".join(f"\n        {name}: {schema}" for name, schema in {**FILE, **(file or {})}.items() if schema)
    one = f"""    get: {{ responses: {{ "200": {{ description: OK, {tag}{content("File", types=types)} }} }} }}\n""" if read else ""
    return f"""openapi: 3.1.0
info: {{ title: Files, version: 1.0.0 }}
security: [ {{ signIn: [] }} ]
paths:
  /bills:
    get: {{ responses: {{ "200": {{ description: OK, {content("Bill", True)} }} }} }}
    post: {{ requestBody: {{ required: true, {content("Bill")} }}, responses: {{ "201": {{ description: Made, {content("Bill")} }} }} }}
  /bills/{{id}}:
{PLACE}
    get: {{ responses: {{ "200": {{ description: OK, {content("Bill")} }} }} }}
  /bill-files:
    get: {{ responses: {{ "200": {{ description: OK, {content("File", True)} }} }} }}
    post: {{ requestBody: {{ required: true, {content("File")} }}, responses: {{ "201": {{ description: Made, {content("File")} }} }} }}
  /bill-files/{{id}}:
{PLACE}
{one}{more}    delete: {{ responses: {{ "204": {{ description: Gone }} }} }}
  /bill-changes:
    get: {{ responses: {{ "200": {{ description: OK, {content("Change", True)} }} }} }}
  /pages:
    get: {{ responses: {{ "200": {{ description: OK, {content("File", True)} }} }} }}
    post: {{ requestBody: {{ required: true, {content("File")} }}, responses: {{ "201": {{ description: Made, {content("File")} }} }} }}
  /pages/{{id}}:
{PLACE}
    get: {{ responses: {{ "200": {{ description: OK, {content("File", types=types)} }} }} }}
components:
  securitySchemes:
    signIn: {{ type: http, scheme: bearer }}
  schemas:
    Bill:
      type: object
      required: [id]
      properties:
        id: {{ type: string, readOnly: true }}
        writer: {{ type: string, readOnly: true }}
    Change:
      type: object
      required: [id, bill]
      properties:
        id: {{ type: string, readOnly: true }}
        bill: {{ type: string, readOnly: true }}
    File:
      type: object
      required: [id, {required}]
      properties:
        id: {{ type: string, readOnly: true }}{properties}
"""


WORDS = "{ of: /bills, item: bill, content: content, type: type, name: name, size: size, at: at, maxBytes: 2000 }"


def weave(files=WORDS, more="", bills="", others=""):
    return f"""openapi: openapi.yaml
resources:
  /bills: {{ {bills} }}
  /bill-files:
    files: {files}
{more}{others}"""


PUT = f'    put: {{ requestBody: {{ required: true, {content("File")} }}, responses: {{ "200": {{ description: OK, {content("File")} }} }} }}\n'
TAG = "headers: { ETag: { schema: { type: string } } }, "
CHANGES = "  /bill-changes:\n    history: { of: /bills, item: bill }\n"

ALL = [
    ("all", "every word", weave(more="    own: { by: workerId, all: true }\n")),
    ("few", "only what it takes", weave("{ of: /bills, item: bill, content: content, type: type }")),
    ("encoding", "a content by its contentEncoding, a table and columns of its own",
     weave(more="    table: photos\n    columns: { at: added_at }\n"),
     contract({"content": "{ type: string, contentEncoding: base64, writeOnly: true }"})),
    ("missing", "properties that the contract lacks", weave(WORDS.replace("at: at", "at: when").replace("name: name", "name: title"))),
    ("types", "properties of another type", weave(),
     contract({"bill": "{ type: integer }", "content": "{ type: string, writeOnly: true }", "name": "{ type: integer }",
               "size": "{ type: number, readOnly: true }", "at": "{ type: string, readOnly: true }"})),
    ("writers", "properties that somebody else writes", weave(),
     contract({"bill": "{ type: string, readOnly: true }", "content": "{ type: string, format: byte }",
               "size": "{ type: integer }", "at": "{ type: string, format: date-time }"}, required="content")),
    ("id", "the id of the file", weave(WORDS.replace("item: bill", "item: id"))),
    ("twice", "a property named twice", weave(WORDS.replace("name: name", "name: bill"))),
    ("no-enum", "a type that may be anything", weave(), contract({"type": "{ type: string }"})),
    ("other-types", "another list of types at the reading", weave(), contract(types=("image/png", "image/gif"))),
    ("no-read", "no reading of one file", weave(), contract(read=False)),
    ("source", "another resource that is not there", weave(WORDS.replace("/bills", "/offers"))),
    ("source-store", "another resource with a store of the application", weave(bills="driven: own")),
    ("itself", "files at themselves", weave(WORDS.replace("/bills", "/bill-files"))),
    ("file", "files at files", weave(others="  /pages:\n    files: { of: /bill-files, item: bill, content: content, type: type }\n")),
    ("history", "files at a history", weave(WORDS.replace("/bills", "/bill-changes"), others=CHANGES)),
    ("changed", "a contract that lets people change a file", weave(), contract(more=PUT)),
    ("tag", "an ETag", weave(), contract(tag=TAG)),
    ("store", "a store of the application", weave(more="    driven: own\n")),
    ("beside", "words that have no effect",
     weave(more="    state: name\n    references: { bill: /bills }\n    columns: { content: bytes }\n    totals: { size: { count: /bills } }\n")),
    ("own", "items that not everybody sees", weave(bills="own: { by: writer }")),
    ("own-too", "files that not everybody sees either", weave(bills="own: { by: writer }", more="    own: { by: workerId }\n")),
    ("own-all", "items that belong to somebody and that everybody sees", weave(bills="own: { by: writer, all: true }")),
    ("no-content", "files without a content", weave("{ of: /bills, item: bill, type: type }")),
    ("huge", "files of any size", weave(WORDS.replace("2000", "104857601"))),
]


def main():
    cases = json.loads(CASES.read_text(encoding="utf-8"))
    kept = [case for case in cases["cases"] if not case["name"].startswith(PREFIX)]
    for name, what, text, *api in ALL:
        folder = FIXTURES / name
        folder.mkdir(parents=True, exist_ok=True)
        (folder / "openapi.yaml").write_text(api[0] if api else contract(), encoding="utf-8")
        (folder / "weave.yaml").write_text(text, encoding="utf-8")
        kept.append({
            "name": f"{PREFIX}{name}: {what}",
            "input": {"weave": f"conformance/declarations/fixtures/files/{name}/weave.yaml"},
            "answer": f"answers/files-{name}.json",
        })
    cases["cases"] = kept
    CASES.write_text(json.dumps(cases, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


main()
