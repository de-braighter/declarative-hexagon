"""The lines of V1, V2, V4, V6 and V7 of VERSIONS.md, each answered from the drawn data alone."""
import copy
import re

from version_documents import Presentation, double_quoted, fingerprint, pins_text, presentations, release
from version_draws import KINDS_OF_RUN, Library, draw_facts, facts_of_kind

COMPILE = {"invalid": "compile"}
EVALUATE = {"invalid": "evaluate"}
# Names that a plain object of JavaScript mishandles, and names whose order by code points differs from their order by
# UTF-16 code units: U+FFFD and U+E000 sort before an astral character by code points and after it by code units.
NOTE_NAMES = ["a", "1", "__proto__", "constructor", "\u00e9", "\ue000", "\ufffd", "\U0001F600", "\ud800"]
NOTE_DATA = {"components": {"schemas": {"Note": {
    "type": "object", "description": "caf\u00e9 \U0001F600",
    "properties": {name: {"type": "string"} for name in NOTE_NAMES}}}}}


def note_schema():
    properties = "".join(f"        {double_quoted(name)}: {{type: string}}\n" for name in NOTE_NAMES)
    return ("components:\n  schemas:\n    Note:\n      type: object\n"
            f"      description: {double_quoted(NOTE_DATA['components']['schemas']['Note']['description'])}\n"
            f"      properties:\n{properties}")


NOTE_SCHEMA = note_schema()


def pins_of(library, rules):
    return {label: fingerprint(rules[label]) for label in library.labels}


def candidates_of(rules):
    return {name: fingerprint(rule) for name, rule in rules.items() if rule.get("returns") == "boolean"}


def load_answer(rules, pins, schemas):
    return {"expected": {"pins": pins, "release": release(rules, pins, schemas), "source": fingerprint(rules)}}


def library_lines(chance, library, law, group, presentation, note):
    """A `fingerprints` and a `load` line of one presentation of one library."""
    rules = library.rules()
    pins = pins_of(library, rules)
    schemas = {"note": NOTE_DATA} if note else {}
    documents = {"rules": presentation.document(rules), "pins": pins_text(pins, chance, spread=note)}
    if note:
        documents["schema:note"] = NOTE_SCHEMA
    base = {"law": law, "group": group}
    return [dict(base, call="fingerprints", label="the candidates of one presentation",
                 documents={"rules": documents["rules"]}, expected=candidates_of(rules)),
            dict(base, call="load", label="a load of one presentation", documents=documents,
                 **load_answer(rules, pins, schemas))]


def presentation_lines(chance, groups):
    lines = []
    for group in range(groups):
        library = Library(chance, text_literal=chance.random() < 0.25)
        note = chance.random() < 0.25
        for presentation in presentations(chance):
            lines += library_lines(chance, library, "V1", f"v1-{group}", presentation, note)
    return lines


def renamed(text, name):
    return re.sub(rf"\b{name}\b", "x" + name, text)


SWAPPED = {"<=": "<", "<": "<=", ">=": ">", ">": ">=", "==": "!="}
OPERATOR = re.compile(r" (<=|>=|==|<|>) ")


def changed_digit(rule):
    """The last number literal of the result, one more; the digits of an escape in a text literal are no constant."""
    result = rule["result"]
    last = list(re.finditer(r"(?<= )\d+\b", result))[-1]
    rule["result"] = result[:last.start()] + str(int(last.group()) + 1) + result[last.end():]
    return "a constant changed by one"


def changed_operator(rule):
    rule["result"] = OPERATOR.sub(lambda match: f" {SWAPPED[match.group(1)]} ", rule["result"], count=1)
    return "an operator changed"


def changed_name(rule):
    first = next(iter(rule["inputs"]))
    rule["inputs"] = {("x" + name if name == first else name): value for name, value in rule["inputs"].items()}
    for member in ("guard", "result"):
        if member in rule:
            rule[member] = renamed(rule[member], first)
    return "an input renamed with every use"


def changed_space(rule):
    rule["result"] = rule["result"].replace(" ", "  ", 1)
    return "a space added inside the result"


def changed_derive(rule):
    rule["derive"] = []
    return "an empty derive added"


def changed_guard(rule):
    if "guard" not in rule:
        return changed_space(rule)
    del rule["guard"]
    return "the guard removed"


# The closed list of V2's changes. Each keeps a valid rule valid, so the oracle's expected value stays right.
CHANGES = [changed_digit, changed_operator, changed_name, changed_space, changed_derive, changed_guard]


def changed(chance, rule):
    """A version with one change of V2, and the change's name; an unchanged rule is refused."""
    before = fingerprint(rule)
    rule = copy.deepcopy(rule)
    label = chance.choice(CHANGES)(rule)
    if fingerprint(rule) == before:
        raise SystemExit(f"a change of V2 left the rule unchanged: {label}")
    return rule, label


def sensitivity_lines(chance, count):
    lines = []
    for group in range(count):
        library = Library(chance)
        rules = library.rules()
        old_pins = pins_of(library, rules)
        if group % 5 == 4 and len(library.labels) > 1:
            rules["pick"]["returns"] = list(reversed(rules["pick"]["returns"]))
            label = "the order of the selector's labels reversed"
        else:
            target = chance.choice(library.labels)
            rules[target], label = changed(chance, rules[target])
        new_pins = pins_of(library, rules)
        text = Presentation(chance, shuffle=True).document(rules)
        base = {"law": "V2", "group": f"v2-{group}"}
        lines.append(dict(base, call="fingerprints", label=f"{label}: only that rule's fingerprint moves",
                          documents={"rules": text}, expected=candidates_of(rules)))
        moved = old_pins != new_pins
        lines.append(dict(base, call="load", label=f"{label}: the old pins " + ("refuse" if moved else "still load"),
                          documents={"rules": text, "pins": pins_text(old_pins, chance)},
                          **(COMPILE if moved else load_answer(rules, old_pins, {}))))
        lines.append(dict(base, call="load", label=f"{label}: the new pins load",
                          documents={"rules": text, "pins": pins_text(new_pins, chance)},
                          **load_answer(rules, new_pins, {})))
    return lines


def continuity_lines(chance, count):
    lines = []
    for index in range(count):
        library = Library(chance)
        while len(library.labels) < 2:
            library = Library(chance)
        rules = library.rules()
        pins = pins_of(library, rules)
        documents = {"rules": Presentation(chance).document(rules), "pins": pins_text(pins, chance)}
        kind = index % 5
        accepted = load_answer(rules, pins, {})
        if kind == 0:
            lines.append(dict(law="V4", call="load", label="the predecessor's pins, unchanged", documents=documents,
                              predecessorPins=pins, **accepted))
        elif kind == 1:
            kept = dict(list(pins.items())[:-1])
            lines.append(dict(law="V4", call="load", label="a new pin beside the predecessor's", documents=documents,
                              predecessorPins=kept, **accepted))
        elif kind == 2:
            documents["pins"] = pins_text(dict(list(pins.items())[1:]), chance)
            lines.append(dict(law="V4", call="load", label="a predecessor's pin dropped", documents=documents,
                              predecessorPins=pins, **COMPILE))
        elif kind == 3:
            replaced = dict(pins, **{library.labels[0]: fingerprint({"other": library.labels[0]})})
            lines.append(dict(law="V4", call="load", label="a predecessor's pin of another rule text",
                              documents=documents, predecessorPins=replaced, **COMPILE))
        else:
            ghost = dict(pins, Retired=fingerprint({"retired": "rule"}))
            lines.append(dict(law="V4", call="load", label="a predecessor's pin of a rule the successor lacks (Q3)",
                              documents=documents, predecessorPins=ghost, **COMPILE))
    return lines + continuity_edges(chance)


def continuity_edges(chance):
    """The edges of V4: no predecessor pins, a pin in capitals, and pins of rules the successor holds unpinned."""
    library = Library(chance)
    while len(library.labels) < 2:
        library = Library(chance)
    rules = library.rules()
    rules["Retired"] = {"inputs": {"day": "integer"}, "returns": "boolean", "result": "day > 10"}
    pins = pins_of(library, rules)
    documents = {"rules": Presentation(chance).document(rules), "pins": pins_text(pins, chance)}
    first = library.labels[0]
    edges = [("no predecessor pins", {}, load_answer(rules, pins, {})),
             ("a predecessor's pin in capitals", {first: pins[first].upper()}, COMPILE),
             ("a predecessor's pin of the selector", {"pick": fingerprint(rules["pick"])}, COMPILE),
             ("a predecessor's pin of a rule the successor holds unpinned (Q3)",
              {first: pins[first], "Retired": fingerprint(rules["Retired"])}, COMPILE)]
    return [dict(law="V4", call="load", label=label, documents=documents, predecessorPins=predecessor, **answer)
            for label, predecessor, answer in edges]


def run_answer(library, rules, pins, facts):
    outcome = library.run(facts)
    if outcome is None:
        return EVALUATE
    version, allowed = outcome
    numbers = {name: {"$number": str(facts[name])} for name in library.fact_order()}
    return {"expected": {"version": version, "allowed": allowed, "release": release(rules, pins, {}),
                         "facts": numbers}}


def faulty_facts(chance, library, facts):
    kind = chance.choice(["missing", "extra", "text"])
    facts = dict(facts)
    if kind == "missing":
        del facts[chance.choice(list(facts))]
    elif kind == "extra":
        facts["unread"] = 1
    else:
        facts[chance.choice(list(facts))] = "5"
    return facts, f"a fact {kind}"


def run_lines(chance, libraries, runs):
    lines = []
    for _ in range(libraries):
        library = Library(chance, text_literal=chance.random() < 0.25)
        while len(library.labels) < 2:
            library = Library(chance, text_literal=chance.random() < 0.25)
        rules = library.rules()
        pins = pins_of(library, rules)
        documents = {"rules": Presentation(chance, shuffle=chance.random() < 0.5).document(rules),
                     "pins": pins_text(pins, chance)}
        for index in range(runs):
            facts, label = draw_facts(chance, library), "a run of the selected version"
            if index % 8 in (1, 2):
                kind = list(KINDS_OF_RUN)[index % 8 - 1]
                drawn = facts_of_kind(chance, library, kind)
                facts, label = (drawn, kind) if drawn else (facts, label)
            if index % 8 == 0:
                facts, label = faulty_facts(chance, library, facts)
                answer = EVALUATE
            else:
                answer = run_answer(library, rules, pins, facts)
            lines.append(dict(law="V6", call="run", label=label, documents=documents, selector="pick",
                              facts=facts, **answer))
    return lines
