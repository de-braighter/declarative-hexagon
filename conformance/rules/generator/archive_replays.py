"""The replay group of ARCHIVE.md §5: replays of recorded archives, and of archives that the generator writes with
one member changed, so that A6 refuses them or, for C4, allows them (A6)."""
from archive_evidence import archive_of

UNKNOWN = "0" * 64


def changed(record, label, change, oracle="generator", **fields):
    evidence = {name: record[name] for name in
                ("release", "documents", "selector", "facts", "result", "inputs", "allow", "store")}
    evidence.update(change)
    files = archive_of(evidence)
    identifier = next(path.split("/")[1] for path in files if path.startswith("decisions/"))
    stated = {"class": "replay"} if oracle == "generator" else {}
    return {"law": "A6", "group": "replays", "label": label, "oracle": oracle, "call": "replay", "files": files,
            "evidence": identifier, **stated, **fields}


def broken_rules(record):
    return {**record["documents"], "rules": record["documents"]["rules"] + "\n: ["}


def refusals(record):
    """Each refusal of A6 and C7, by its label and change of the evidence."""
    return [
        ("documents that do not load", {"documents": broken_rules(record)}),
        ("an unknown selector", {"selector": record["selector"] + "-unknown"}),
        ("facts that do not bind", {"facts": {}}),
        ("an allow of a text", {"allow": "version"}),
        ("an allow of a record", {"allow": "facts"}),
        ("an allow of $", {"allow": "$"}),
        ("an allow of invalid form", {"allow": "allowed..x"}),
        ("an allow that does not read", {"allow": "missing"}),
        ("a store path that does not read", {"store": {"p": "missing"}, "allow": None}),
        ("a store path of invalid form", {"store": {"p": "a..b"}, "allow": None}),
    ]


def allowed_cases(record):
    """C4: without allow a replay is allowed and reads every store path."""
    return [("no allow, store paths", {"allow": None, "store": {"v": "version", "f": "facts", "all": "$"}})]


def replays(chance, records, line):
    rows = []
    for record in records:
        altered = record.get("altered")
        if altered:
            rows.append(line("A6", "replays", f"a replay of a record with a changed {altered}", "replay", record,
                             oracle="generator", **{"class": "replay"}))
            continue
        rows.append(line("A6", "replays", "a replay", "replay", record))
        trusted = chance.choice([[record["release"], UNKNOWN], [UNKNOWN], []])
        oracle = "java" if record["release"] in trusted else "generator"
        stated = {} if oracle == "java" else {"class": "replay"}
        rows.append(line("A6", "replays", f"a replay trusting {len(trusted)} releases", "replay", record,
                         oracle=oracle, trusted=trusted, **stated))
    replayable = [record for record in records if not record.get("altered")]
    for record in chance.sample(replayable, 8):
        rows += [changed(record, label, change) for label, change in refusals(record)]
        rows += [changed(record, label, change, oracle="java") for label, change in allowed_cases(record)]
    return rows
