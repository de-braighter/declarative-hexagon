"""Writes layout.json: invented sections, tones and conditions of display over the examples, judged alike by both builds.

Each file draws on the fields and the values of choices that the view of its weave file holds, mixed with names and
values that do not exist and members of the wrong form. Run it from this folder: python3 layout_cases.py [count] [seed].
The answers come from the Java build (UiCasesTest -Dconformance.write=true).
"""
import json
import random
import sys

COUNT = int(sys.argv[1]) if len(sys.argv) > 1 else 200
SEED = int(sys.argv[2]) if len(sys.argv) > 2 else 20261225

BASES = {
    "orders-default": "conformance/ui/fixtures/orders/weave.yaml",
    "example-shop": "example/shop/weave.yaml",
    "example-tasks": "example/tasks/weave.yaml",
    "baskets-default": "conformance/ui/fixtures/baskets/weave.yaml",
}
TONES = ["neutral", "info", "success", "warning", "danger"]
ODD = ["", "id", "colour", "RED", "1", "ß", "Ünïcode", "null", "true", None, 1, 2.5, [], {}]


def pools_of(answer):
    """Per path the fields of an item, the values of each choice, and the inner fields of each list."""
    view = json.load(open(f"answers/{answer}.app.json"))
    pools = {}
    for page in view["pages"]:
        choices = {f["name"]: f["schema"]["enum"] for f in page["fields"] if "enum" in f["schema"]}
        inner = {f["name"]: [i["name"] for i in f["fields"]] for f in page["fields"] if "fields" in f}
        pools[page["path"]] = {"fields": [f["name"] for f in page["fields"]], "choices": choices, "inner": inner}
    return pools


def name(rng, known):
    return rng.choice(ODD[:8]) if rng.random() < 0.04 or not known else rng.choice(known)


def value(rng, values):
    return rng.choice(ODD) if rng.random() < 0.04 or not values else rng.choice([v for v in values if v is not None] or ["x"])


def tones(rng, pool, chosen):
    if rng.random() < 0.03:
        return rng.choice(ODD)
    values = pool["choices"].get(chosen, [])
    return {str(value(rng, values)): rng.choice(TONES + ["loud"]) if rng.random() < 0.03 else rng.choice(TONES)
            for _ in range(rng.randint(1, 3))}


def when(rng, pool, chosen):
    if rng.random() < 0.03:
        return rng.choice(ODD)
    others = [one for one in pool["choices"] if one != chosen] or pool["fields"]
    other = name(rng, others) if rng.random() < 0.95 else chosen
    values = pool["choices"].get(other, [])
    shown = sorted({json.dumps(value(rng, values)) for _ in range(rng.randint(1, 3))})
    shown = [json.loads(one) for one in shown]
    return {other: shown if rng.random() < 0.95 else rng.choice(ODD)} if rng.random() < 0.95 else {other: shown, "x": ["y"]}


def field(rng, pool, chosen, inner):
    entry = {}
    is_choice = chosen in pool["choices"]
    if rng.random() < (0.7 if is_choice else 0.05):
        entry["tones"] = tones(rng, pool, chosen)
    if pool["choices"] and rng.random() < 0.5:
        entry["when"] = when(rng, pool, chosen)
    if inner and rng.random() < 0.15:
        entry["fields"] = {name(rng, inner): {"when": when(rng, pool, chosen)} for _ in range(rng.randint(1, 2))}
    return entry


def sections(rng, pool):
    if rng.random() < 0.03:
        return rng.choice(ODD)
    left = list(pool["fields"])
    rng.shuffle(left)
    made = []
    for _ in range(rng.randint(1, 3)):
        taken = [left.pop() for _ in range(min(len(left), rng.randint(1, 3)))]
        if rng.random() < 0.08:
            taken.append(name(rng, pool["fields"] + ["id", "colour"]))
        section = {"title": rng.choice(["Head", "Ä", "Lines"]) if rng.random() < 0.95 else rng.choice(ODD), "fields": taken}
        if rng.random() < 0.03:
            section.pop(rng.choice(["title", "fields"]))
        made.append(section)
    return made


def page(rng, pool):
    made = {}
    if rng.random() < 0.6:
        made["sections"] = sections(rng, pool)
    names = pool["fields"] + ["colour"] if rng.random() < 0.1 else pool["fields"]
    made["fields"] = {}
    for _ in range(rng.randint(1, 4)):
        chosen = rng.choice(names)
        made["fields"][chosen] = field(rng, pool, chosen, pool["inner"].get(chosen, []))
    return made


def main():
    rng = random.Random(SEED)
    pools = {base: pools_of(base) for base in BASES}
    cases = []
    for number in range(COUNT):
        base = rng.choice(sorted(BASES))
        path = rng.choice(sorted(pools[base]))
        ui = {"pages": {path: page(rng, pools[base][path])}}
        cases.append({"name": f"layout-{number:03d}", "input": {"weave": BASES[base], "ui": json.dumps(ui, ensure_ascii=False)}})
    with open("layout.json", "w") as file:
        json.dump({"seed": SEED, "cases": cases}, file, indent=2, ensure_ascii=False)
        file.write("\n")


main()
