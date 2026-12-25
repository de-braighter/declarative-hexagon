"""Writes generated.json: invented ui.yaml files over the examples, which both builds must judge alike.

Each file is built from the names that the view of its weave file holds, mixed with names that do not exist,
values of the wrong type and the forms of YAML that Java reads in its own way. Run it from this folder:
python3 ui_cases.py [count] [seed]. The answers come from the Java build (UiCasesTest -Dconformance.write=true).
"""
import json
import random
import sys

COUNT = int(sys.argv[1]) if len(sys.argv) > 1 else 300
SEED = int(sys.argv[2]) if len(sys.argv) > 2 else 20261225

BASES = {
    "example-shop": "example/shop/weave.yaml",
    "example-tasks": "example/tasks/weave.yaml",
    "example-expenses": "example/expenses/weave.yaml",
    "example-renewal": "example/renewal/weave.yaml",
    "baskets-default": "conformance/ui/fixtures/baskets/weave.yaml",
    "names-default": "conformance/ui/fixtures/names/weave.yaml",
}

ODD_TEXTS = ["", " ", "Ünïcode ß", "ǅ", "𐐨word", "a\tb", "line\nbreak", "#", "'", '"', "{x}", "null", "true",
             "1.0", "~", "---", "-", "/", "//", "/x/", "İ", "ΣΑΣ", "日本", "\u0085", "\u2028", "x\u0000y"]
ODD_VALUES = [None, True, False, 0, 1, -7, 1.0, 2.5, 1e300, [], {}, ["a"], {"a": "b"}, 12345678901234567890]


def pools_of(answer):
    """The names that one view holds: its paths, and per path its fields, actions, inputs and searches."""
    view = json.load(open(f"answers/{answer}.app.json"))
    pages = {}
    for page in view["pages"]:
        fields = [field["name"] for field in page["fields"]]
        entries = {field["name"]: [inner["name"] for inner in field.get("fields", [])] for field in page["fields"]}
        actions = {action["name"]: [inner["name"] for inner in action.get("fields", [])] for action in page["actions"]}
        searches = [field["name"] for field in page["search"]]
        pages[page["path"]] = {"fields": fields, "entries": entries, "actions": actions, "searches": searches}
    return pages


def pick(rng, known, odd_share=0.25):
    return rng.choice(ODD_TEXTS + ["unknown", "colour"]) if rng.random() < odd_share or not known else rng.choice(known)


def text(rng):
    return rng.choice(["Words", "Other words", "Ä"] + ODD_TEXTS) if rng.random() < 0.85 else rng.choice(ODD_VALUES)


def field(rng, paths, inner, depth):
    entry = {}
    for _ in range(rng.randint(0, 3)):
        key = rng.choice(["label", "from", "show", "entry", "fields", "colour"])
        if key == "from":
            entry[key] = rng.choice(paths + ["/nothing", "owners", None, 5]) if rng.random() < 0.9 else text(rng)
        elif key == "show":
            entry[key] = rng.choice(["name", "label", "nr", "id", "fullName", None, 1])
        elif key == "fields":
            entry[key] = {pick(rng, inner): field(rng, paths, [], depth + 1) for _ in range(rng.randint(0, 2))} if depth < 2 else text(rng)
        else:
            entry[key] = text(rng)
    return entry if rng.random() < 0.95 else rng.choice(ODD_VALUES)


def page(rng, pool, paths):
    own = {}
    for _ in range(rng.randint(0, 4)):
        key = rng.choice(["title", "list", "fields", "actions", "colour"])
        if key == "list":
            own[key] = [pick(rng, pool["fields"]) for _ in range(rng.randint(0, 4))] if rng.random() < 0.9 else text(rng)
        elif key == "fields":
            names = pool["fields"] + pool["searches"]
            own[key] = {pick(rng, names): field(rng, paths, pool["entries"].get(name, []), 0)
                        for name in names[: rng.randint(0, 4)] or ["x"]}
        elif key == "actions":
            own[key] = {pick(rng, list(pool["actions"])): {"label": text(rng)} if rng.random() < 0.5 else
                        {"fields": {pick(rng, inputs): field(rng, paths, [], 1) for inputs in [sum(pool["actions"].values(), [])]}}
                        for _ in range(rng.randint(0, 2))}
        else:
            own[key] = text(rng)
    return own if rng.random() < 0.93 else rng.choice(ODD_VALUES)


def ui_of(rng, pools):
    paths = list(pools)
    differences = {}
    if rng.random() < 0.5:
        differences["title"] = text(rng)
    if rng.random() < 0.9:
        chosen = rng.sample(paths, rng.randint(0, len(paths))) + (["/nothing", "x"] if rng.random() < 0.2 else [])
        differences["pages"] = {path: page(rng, pools.get(path, pools[paths[0]]), paths) for path in chosen}
    if rng.random() < 0.05:
        differences["colour"] = "red"
    written = json.dumps(differences, ensure_ascii=rng.random() < 0.5)
    return yaml_form(rng, written)


def yaml_form(rng, written):
    """The text as JSON, which is YAML too, or with a form of YAML that Java reads in its own way."""
    choice = rng.random()
    if choice < 0.8:
        return written
    if choice < 0.85:
        return "# a comment\n---\n" + written + "\n# the end\n"
    if choice < 0.9:
        return "title: &name Shop\npages: { /claims: { title: *name } }\n"
    if choice < 0.95:
        return rng.choice(["", "~", "''", "[]", "5", "1.0", "yes", "title: 1.0", "title: 0x1F", "title: 1_000",
                           "title: on", "title: 2024-01-01", "title: .inf", "title: 1:30", "pages: { /claims: {}, /claims: {} }",
                           "title: a\n---\ntitle: [", "? [a]\n: b", "title: !!str 5", "pages:\n  /claims:\n    list:\n      - text\n      - text\n"])
    return written[: rng.randint(0, len(written))]


def main():
    rng = random.Random(SEED)
    pools = {base: pools_of(base) for base in BASES}
    cases = []
    for number in range(COUNT):
        base = rng.choice(sorted(BASES))
        cases.append({"name": f"generated-{number:05d}", "input": {"weave": BASES[base], "ui": ui_of(rng, pools[base])}})
    with open("generated.json", "w", encoding="utf-8") as file:
        json.dump({"seed": SEED, "cases": cases}, file, indent=1, ensure_ascii=False)
        file.write("\n")


if __name__ == "__main__":
    main()
