"""Writes words.json: invented languages and words of the page, judged alike by both builds.

The words are the English words that the schema of ui.yaml names, mixed with words it does not name, values that put in
what their English words put in or not, and members of the wrong form. Run it from this folder:
python3 words_cases.py [count] [seed]. The answers come from the Java build (UiCasesTest -Dconformance.write=true).
"""
import json
import random
import re
import sys

COUNT = int(sys.argv[1]) if len(sys.argv) > 1 else 100
SEED = int(sys.argv[2]) if len(sys.argv) > 2 else 20261225
WEAVE = "conformance/ui/fixtures/orders/weave.yaml"
SCHEMA = json.load(open("../../schema/ui.schema.json"))
ENGLISH = sorted(SCHEMA["properties"]["words"]["properties"])
LANGUAGES = ["de", "de-CH", "fr", "rm", "gsw-CH", "en-GB", "DE", "deutsch", "", "de_CH", "x", "de-", 1, None, ["de"]]
STRANGE = ["Hello", "save", "Save ", "", "{item}", "New:{item}", "Ünïcode"]
ODD = ["", 1, True, None, [], {"de": "Speichern"}]
SIGNS = ["ä", "ß", "é", "🙂", " ", "{", "}", "{x", "{ITEM}", "{1}"]


def put_in_of(english):
    return re.findall(r"\{([a-z]+)\}", english)


def own_word(rng, english):
    roll = rng.random()
    if roll < 0.06:
        return rng.choice(ODD)
    names = put_in_of(english)
    parts = ["Wort"] + [f"{{{rng.choice(names)}}}" for _ in range(rng.randint(0, 2)) if names]
    if roll < 0.2:
        parts.append(rng.choice(["{thing}", "{number}", "{item}", "{total}", "{name}"]))
    if roll > 0.9:
        parts.append(rng.choice(SIGNS))
    rng.shuffle(parts)
    return " ".join(parts)


def ui_of(rng):
    made = {}
    if rng.random() < 0.5:
        made["language"] = rng.choice(LANGUAGES)
    if rng.random() < 0.05:
        made["words"] = rng.choice(ODD)
        return made
    words = {}
    for _ in range(rng.randint(1, 8)):
        english = rng.choice(STRANGE) if rng.random() < 0.05 else rng.choice(ENGLISH)
        words[english] = own_word(rng, english)
    made["words"] = words
    return made


def main():
    rng = random.Random(SEED)
    cases = []
    for number in range(COUNT):
        ui = json.dumps(ui_of(rng), ensure_ascii=False)
        cases.append({"name": f"words-{number:03d}", "input": {"weave": WEAVE, "ui": ui}})
    with open("words.json", "w") as file:
        json.dump({"seed": SEED, "cases": cases}, file, indent=2, ensure_ascii=False)
        file.write("\n")


main()
