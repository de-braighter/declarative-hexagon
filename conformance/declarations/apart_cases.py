"""Writes fixtures/apart/: files that the readers of YAML 1.1 and 1.2 read apart, which every build refuses.

A tag such as !!str or the plain !, an alias as a key, and a line broken by U+0085, U+2028 or U+2029 refuse a weave
file or a contract, as they refuse a ui.yaml. A tag in a later document changes nothing, since a build reads only the
first; such a line break refuses the whole text.
"""
import json
import pathlib

HERE = pathlib.Path(__file__).parent
ROOT = HERE / "fixtures" / "apart"
NOTES = (HERE / "fixtures" / "notes" / "openapi.yaml").read_text()
WEAVE = "openapi: openapi.yaml\nresources:\n  /notes: {}\n"
ASYNC = (HERE / "fixtures" / "alias-asyncapi" / "asyncapi.yaml").read_text()
ASYNC_WEAVE = (HERE / "fixtures" / "alias-asyncapi" / "weave.yaml").read_text()

CASES = {
    "weave-tag": ("a weave file that names a type by a tag", {"weave.yaml": WEAVE.replace("openapi: openapi.yaml", "openapi: !!str openapi.yaml")}),
    "weave-own-tag": ("a weave file with a tag of its own", {"weave.yaml": WEAVE.replace("openapi: openapi.yaml", "openapi: !file openapi.yaml")}),
    "weave-plain-tag": ("a weave file with the plain tag ! on a text", {"weave.yaml": WEAVE.replace("openapi: openapi.yaml", "openapi: ! openapi.yaml")}),
    "weave-plain-tag-of-map": ("a weave file with the plain tag ! on a mapping", {"weave.yaml": WEAVE.replace("/notes: {}", "/notes: ! {}")}),
    "weave-verbatim-plain-tag": ("a weave file with the plain tag written verbatim", {"weave.yaml": WEAVE.replace("openapi: openapi.yaml", "openapi: !<!> openapi.yaml")}),
    "weave-escaped-plain-tag": ("a weave file with the plain tag written in escapes", {"weave.yaml": WEAVE.replace("openapi: openapi.yaml", "openapi: !<%21> openapi.yaml")}),
    "weave-tag-of-map": ("a weave file that names a mapping by a tag", {"weave.yaml": WEAVE.replace("/notes: {}", "/notes: !!map {}")}),
    "weave-alias-key": ("a weave file with an alias as a key", {"weave.yaml": WEAVE.replace("/notes: {}", "/notes: { table: &name notes }\n  *name : {}")}),
    "weave-next-line": ("a weave file broken by U+0085", {"weave.yaml": "# a\u0085b\n" + WEAVE}),
    "weave-line-separator": ("a weave file broken by U+2028", {"weave.yaml": WEAVE.replace("openapi: openapi.yaml", "openapi: \"openapi\u2028.yaml\"")}),
    "weave-paragraph-separator": ("a weave file broken by U+2029", {"weave.yaml": WEAVE + "# \u2029\n"}),
    "weave-tag-in-later-document": ("a weave file with a tag in a later document", {"weave.yaml": WEAVE + "---\nopenapi: !!str other.yaml\n"}),
    "contract-tag": ("a contract that names a type by a tag", {"openapi.yaml": NOTES.replace("title: Notes", "title: !!str Notes")}),
    "contract-alias-key": ("a contract with an alias as a key", {"openapi.yaml": NOTES.replace("version: 1.0.0", "version: &v 1.0.0, *v : x")}),
    "contract-line-separator": ("a contract broken by U+2028", {"openapi.yaml": NOTES + "# \u2028\n"}),
    "contract-reference-tag": ("a file that a contract refers to with a tag", {
        "openapi.yaml": NOTES.replace('$ref: "#/components/schemas/Note"', '$ref: "note.yaml#/Note"'),
        "note.yaml": "Note: { type: object, required: [id], properties: { id: { type: !!str string, readOnly: true } } }\n"}),
    "messages-tag": ("an AsyncAPI contract that names a type by a tag", {
        "weave.yaml": ASYNC_WEAVE, "asyncapi.yaml": ASYNC.replace("asyncapi: 3.0.0", "asyncapi: !!str 3.0.0")}),
    "messages-paragraph-separator": ("an AsyncAPI contract broken by U+2029", {
        "weave.yaml": ASYNC_WEAVE, "asyncapi.yaml": ASYNC + "# \u2029\n"}),
}


def write_case(name: str, files: dict) -> None:
    folder = ROOT / name
    folder.mkdir(parents=True, exist_ok=True)
    defaults = {"weave.yaml": WEAVE, "openapi.yaml": NOTES} if "asyncapi.yaml" not in files else {}
    for file, text in {**defaults, **files}.items():
        (folder / file).write_text(text, encoding="utf-8")


def main() -> None:
    cases_file = HERE / "cases.json"
    cases = json.loads(cases_file.read_text())
    kept = [case for case in cases["cases"] if not case["name"].startswith("apart-")]
    for name, (title, files) in CASES.items():
        write_case(name, files)
        kept.append({"name": f"apart-{name}: {title}",
                     "input": {"weave": f"conformance/declarations/fixtures/apart/{name}/weave.yaml"},
                     "answer": f"answers/apart-{name}.json"})
    cases["cases"] = kept
    cases_file.write_text(json.dumps(cases, indent=2, ensure_ascii=False) + "\n")


if __name__ == "__main__":
    main()
