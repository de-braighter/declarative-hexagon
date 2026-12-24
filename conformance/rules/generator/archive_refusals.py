"""The refused records of ARCHIVE.md §5: evidence that a read would refuse, which a record and `identify` refuse
before they write anything (A1, C1)."""
DEEP = 1_000
WIDEST = 10_000


def nested(depth):
    value = []
    for _ in range(depth):
        value = [value]
    return value


def nested_records(depth):
    value = {}
    for _ in range(depth):
        value = {"r": value}
    return value


def changes():
    """Each change of an evidence that C1 refuses, by its label."""
    # Only changes that both typed surfaces can carry: a null for a text or a mapping, a value of another kind
    # inside a mapping, and values nested past the bound of ExactValues' read.
    return [
        ("a release of null", {"release": None}),
        ("a selector of null", {"selector": None}),
        ("facts of null", {"facts": None}),
        ("inputs of null", {"inputs": None}),
        ("a store of null", {"store": None}),
        ("documents of null", {"documents": None}),
        ("an input description that is a number", {"inputs": {"x": 1}}),
        ("an input description of null", {"inputs": {"x": None}}),
        ("a store path that is a Boolean", {"store": {"p": True}}),
        ("a store path that is a list", {"store": {"p": ["allowed"]}}),
        ("a document that is a number", {"documents": {"rules": 1, "pins": "{}"}}),
        ("a document of null", {"documents": {"rules": None, "pins": "{}"}}),
        # The entry and `facts` hold a fact, so a fact of DEEP - 2 lists has its innermost list inside DEEP others.
        ("a fact whose innermost list lies inside 1,000 others", {"facts": {"f": nested(DEEP - 2)}}),
        ("a result whose innermost list lies inside 1,000 others", {"result": nested(DEEP - 1)}),
        ("a fact whose innermost record lies inside 1,000 others", {"facts": {"f": nested_records(DEEP - 2)}}),
    ]


def edge_records(chance, earlier):
    """Records at the edge of §2 that a read takes, so they record (A1): a list inside 999 others, 10,000 digits."""
    plain = [row for row in earlier if row["group"] == "records" and "altered" not in row]
    edges = [("a fact whose innermost list lies inside 999 others", {"facts": {"f": nested(DEEP - 3)}}),
             ("a result whose innermost list lies inside 999 others", {"result": nested(DEEP - 2)}),
             ("a fact of 10,000 digits", {"facts": {"f": {"$number": "9" * WIDEST}}}),
             ("a fact with a denominator of 10,000 digits", {"facts": {"f": {"$number": "1/" + "9" * WIDEST}}})]
    rows = []
    for label, change in edges:
        row = {key: value for key, value in chance.choice(plain).items() if key not in ("runs", "evidence")}
        rows.append({**row, **change, "law": "A1", "group": "records", "label": label, "oracle": "java"})
    return rows


def refused_records(chance, earlier):
    plain = [row for row in earlier if row["group"] == "records" and "altered" not in row]
    rows = []
    for call in ("record", "identify"):
        for label, change in changes():
            row = {key: value for key, value in chance.choice(plain).items() if key != "runs"}
            rows.append({**row, **change, "law": "A1", "group": "refused records", "label": f"{call}: {label}",
                         "oracle": "generator", "call": call, "class": call})
    return rows
