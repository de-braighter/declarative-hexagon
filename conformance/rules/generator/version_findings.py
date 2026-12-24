"""The cases of finding F6 of VERSIONS.md, Amendment 3: the documents that a call of fingerprints refuses.

They come after the freeze, so they lie in a file of their own and leave versions.jsonl unchanged.
Run from conformance/rules: python3 generator/version_findings.py
"""
import json

SOURCE = "versions.jsonl"
TARGET = "version-findings.jsonl"
VALID_SCHEMA = "a: b\n"
BROKEN_SCHEMA = "a: [b\n"


def first_valid_candidates():
    with open(SOURCE, encoding="utf-8") as lines:
        for line in lines:
            row = json.loads(line)
            if row["call"] == "fingerprints" and "expected" in row and list(row["documents"]) == ["rules"]:
                return row
    raise SystemExit("no valid fingerprints line")


def line(number, label, documents, answer):
    row = {"id": f"f6-{number}", "law": "V5", "group": "f6", "call": "fingerprints", "label": label,
           "documents": documents}
    row.update(answer)
    return row


def lines():
    source = first_valid_candidates()
    rules = source["documents"]["rules"]
    refused = {"invalid": "compile"}
    return [
        line(0, "an empty schema name", {"rules": rules, "schema:": VALID_SCHEMA}, refused),
        line(1, "a pins document, which only a load reads", {"rules": rules, "pins": "x: y\n"}, refused),
        line(2, "no rules document", {"schema:a": VALID_SCHEMA}, refused),
        line(3, "a broken schema before an unknown document", {"rules": rules, "schema:a": BROKEN_SCHEMA,
                                                               "other": ""}, refused),
        line(4, "a schema that no rule references", {"rules": rules, "schema:extra": VALID_SCHEMA},
             {"expected": source["expected"]}),
    ]


def main():
    with open(TARGET, "w", encoding="utf-8", newline="\n") as target:
        for row in lines():
            target.write(json.dumps(row, ensure_ascii=True) + "\n")


if __name__ == "__main__":
    main()
