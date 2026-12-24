"""The lines of V5, of the selector's refusals of V6, of V7 and of the places Q1 to Q5 (VERSIONS.md §3, §3.1).

Each refusal changes one control of an accepted base in one place; the base itself is a line too."""
import copy
import json

from version_cases import COMPILE, candidates_of, load_answer, pins_of, run_answer
from version_documents import Presentation, double_quoted, fingerprint, pins_text
from version_draws import Library, draw_facts

MEASURE = {"inputs": {"day": "integer"}, "returns": "number", "result": "day / 2"}
RETIRED = {"inputs": {"day": "integer"}, "returns": "boolean", "result": "day > 10"}


def base_library(chance):
    library = Library(chance)
    while len(library.labels) < 2:
        library = Library(chance)
    return library


def pin_lines(chance, library):
    rules = library.rules()
    rules["Retired"] = RETIRED
    rules["measure"] = MEASURE
    pins = pins_of(library, rules)
    text = Presentation(chance).document(rules)
    first = library.labels[0]
    good = pins_text(pins, chance)

    def load(label, documents, answer):
        return dict(law="V5", call="load", label=label, documents=documents, **answer)

    def with_pins(changes):
        return pins_text(dict(pins, **changes), chance)

    accepted = load_answer(rules, pins, {})
    retired_pins = dict(pins, Retired=fingerprint(RETIRED))
    block_pins = "".join(f"{name}: {pin}\n" for name, pin in pins.items())
    return [
        load("the base loads", {"rules": text, "pins": good}, accepted),
        load("pins written as a YAML block", {"rules": text, "pins": block_pins}, accepted),
        load("pins spread over lines", {"rules": text, "pins": pins_text(pins, chance, spread=True)}, accepted),
        load("a pinned rule that no selector offers (Q2)", {"rules": text, "pins": pins_text(retired_pins, chance)},
             load_answer(rules, retired_pins, {})),
        load("no rules document", {"pins": good}, COMPILE),
        load("no pins document", {"rules": text}, COMPILE),
        load("a document of another name", {"rules": text, "pins": good, "extra": "a: b\n"}, COMPILE),
        load("a schema without a name", {"rules": text, "pins": good, "schema:": "a: b\n"}, COMPILE),
        load("a schema document of YAML that leaves the subset", {"rules": text, "pins": good,
                                                                    "schema:s": "a: 'b\n  c'\n"}, COMPILE),
        load("empty pins", {"rules": text, "pins": "{}\n"}, COMPILE),
        load("a pin that is a list", {"rules": text, "pins": with_pins({first: [pins[first]]})}, COMPILE),
        load("a pin in capitals", {"rules": text, "pins": with_pins({first: pins[first].upper()})}, COMPILE),
        load("a pin of 63 digits", {"rules": text, "pins": with_pins({first: pins[first][:-1]})}, COMPILE),
        load("a pin of 65 digits", {"rules": text, "pins": with_pins({first: pins[first] + "0"})}, COMPILE),
        load("a pin that is no hex", {"rules": text, "pins": with_pins({first: "g" + pins[first][1:]})}, COMPILE),
        load("a pin of no rule", {"rules": text, "pins": with_pins({"Ghost": pins[first]})}, COMPILE),
        load("a pin of a rule that returns a number",
             {"rules": text, "pins": with_pins({"measure": fingerprint(MEASURE)})}, COMPILE),
        load("a pin of the selector", {"rules": text, "pins": with_pins({"pick": fingerprint(rules["pick"])})},
             COMPILE),
        load("a pin of another rule's fingerprint",
             {"rules": text, "pins": with_pins({first: pins[library.labels[1]]})}, COMPILE),
        load("a pin named twice (Q1)", {"rules": text, "pins": duplicated(pins, first)}, COMPILE),
        load("a rule document that does not compile", {"rules": text + "broken:\n  inputs: {}\n", "pins": good},
             COMPILE),
    ]


def duplicated(pins, name):
    members = [f"{json.dumps(key)}: {json.dumps(pin)}" for key, pin in pins.items()]
    members.append(f"{json.dumps(name)}: {json.dumps(pins[name])}")
    return "{" + ", ".join(members) + "}\n"


def selector_lines(chance, library):
    """A selector refused at compile changes one control; the controls run."""
    lines = []

    def selection(label, rules, pins, answer=None):
        documents = {"rules": Presentation(chance).document(rules), "pins": pins_text(pins, chance)}
        facts = draw_facts(chance, library)
        outcome = answer if answer is not None else run_answer(library, rules, pins, facts)
        lines.append(dict(law="V6", call="run", label=label, documents=documents, selector="pick", facts=facts,
                          **outcome))

    rules = library.rules()
    pins = pins_of(library, rules)
    first, last = library.labels[0], library.labels[-1]
    selection("the base selects and runs", rules, pins)
    lines.append(dict(law="V6", call="run", label="an unknown selector", selector="choose", facts={},
                      documents={"rules": Presentation(chance).document(rules), "pins": pins_text(pins, chance)},
                      **COMPILE))
    for returns, label in (("integer", "a selector that returns an integer"),
                           ("string", "a selector that returns an open text"),
                           ("boolean", "a selector that returns a boolean")):
        changed = copy.deepcopy(rules)
        changed["pick"]["returns"] = returns
        changed["pick"]["result"] = {"integer": "day", "string": "'A'", "boolean": "day > 0"}[returns]
        selection(label, changed, pins, COMPILE)
    selection("a label that is not pinned", rules, {name: pin for name, pin in pins.items() if name != last}, COMPILE)
    absent = copy.deepcopy(rules)
    absent["pick"]["returns"] = library.labels[:-1] + ["Zed"]
    absent["pick"]["result"] = absent["pick"]["result"].replace(f"'{last}'", "'Zed'")
    selection("a label that is no rule", absent, pins, COMPILE)
    wider = copy.deepcopy(rules)
    wider[last]["inputs"]["extra"] = "integer"
    selection("a version with one input more", wider, pins_of(library, wider), COMPILE)
    typed = copy.deepcopy(rules)
    term = next(iter(typed[last]["inputs"]))
    typed[last]["inputs"][term] = "number"
    selection("a version that reads an input as another type", typed, pins_of(library, typed), COMPILE)
    shared = copy.deepcopy(rules)
    shared["pick"]["inputs"][term] = "number"
    selection("a selector that reads a version's input as another type", shared, pins, COMPILE)
    ordered = copy.deepcopy(rules)
    ordered[last]["inputs"] = dict(reversed(list(ordered[last]["inputs"].items())))
    selection("versions with the same inputs in another order (control)", ordered, pins_of(library, ordered))
    labelled = copy.deepcopy(rules)
    for label in library.labels:
        labelled[label]["inputs"]["kind"] = ["X", "Y"] if label != last else ["Y", "X"]
    selection("versions that read an enumeration in two label orders", labelled, pins_of(library, labelled), COMPILE)
    sharing = copy.deepcopy(rules)
    sharing["pick"]["inputs"]["kind"] = ["Y", "X"]
    for label in library.labels:
        sharing[label]["inputs"]["kind"] = ["X", "Y"]
    selection("a selector that reads a version's enumeration in another label order", sharing,
              pins_of(library, sharing), COMPILE)
    clashing = copy.deepcopy(rules)
    twin = first.swapcase() if first.swapcase() != first else first + "x"
    clashing[twin] = copy.deepcopy(rules[first])
    clashing["pick"]["returns"] = [first, twin]
    clashing["pick"]["result"] = f"'{first}' if day < 100 else '{twin}'"
    clashing_pins = dict(pins, **{twin: fingerprint(clashing[twin])})
    answer = COMPILE if twin.lower() == first.lower() else None
    if answer is not None:
        selection("two versions whose names differ in case alone", clashing, clashing_pins, answer)
    named = copy.deepcopy(rules)
    named["Pick"] = copy.deepcopy(rules[first])
    named["pick"]["returns"] = [first, "Pick"]
    named["pick"]["result"] = f"'{first}' if day < 100 else 'Pick'"
    selection("a version whose name differs from the selector's in case alone", named,
              dict(pins, Pick=fingerprint(named["Pick"])), COMPILE)
    nested = copy.deepcopy(rules)
    nested["inner"] = copy.deepcopy(rules["pick"])
    nested["pick"]["returns"] = [first, "inner"]
    nested["pick"]["result"] = f"'{first}' if day < 100 else 'inner'"
    selection("a selector that offers another selector (Q5)", nested, pins, COMPILE)
    return lines + single_label_lines(chance)


def single_label_lines(chance):
    """A selector of one label (Q4) selects it on every run."""
    library = Library(chance)
    while len(library.labels) != 1:
        library = Library(chance)
    rules = library.rules()
    pins = pins_of(library, rules)
    documents = {"rules": Presentation(chance).document(rules), "pins": pins_text(pins, chance)}
    lines = []
    for _ in range(4):
        facts = draw_facts(chance, library)
        lines.append(dict(law="V6", call="run", label="a selector of one label (Q4)", documents=documents,
                          selector="pick", facts=facts, **run_answer(library, rules, pins, facts)))
    return lines


def candidate_lines(chance, count):
    lines = []
    for _ in range(count):
        library = Library(chance)
        rules = library.rules()
        rules["measure"] = MEASURE
        if chance.random() < 0.5:
            rules["Retired"] = RETIRED
        text = Presentation(chance, shuffle=True).document(rules)
        lines.append(dict(law="V7", call="fingerprints", label="the candidates are the rules of a plain boolean",
                          documents={"rules": text}, expected=candidates_of(rules)))
    return lines


def candidate_refusals(chance):
    """`fingerprints` refused at compile, and the edges of the subset's 50 aliases to collections (V7)."""
    library = base_library(chance)
    rules = library.rules()
    text = Presentation(chance).document(rules)
    lines = [dict(law="V7", call="fingerprints", label=label, documents=documents, **answer) for label, documents, answer in [
        ("a rule that does not compile", {"rules": text + "broken:\n  inputs: {}\n"}, COMPILE),
        ("a reference to a schema that is not given",
         {"rules": text + "Fit:\n  inputs: {terms: \"shop#/components/schemas/Terms\"}\n  returns: boolean\n"
                          "  result: terms.months <= 48\n"}, COMPILE),
        ("an unreferenced schema document that is no YAML of the subset",
         {"rules": text, "schema:loose": "a: 'b\n  c'\n"}, COMPILE),
        ("an unreferenced schema document of the subset that is no OpenAPI",
         {"rules": text, "schema:loose": "a: b\n"}, {"expected": candidates_of(rules)}),
    ]]
    return lines + [alias_line(50), alias_line(51)]


def alias_line(aliases):
    """A document of `aliases` aliases to one anchored collection; the subset admits 50 (S5 of review 1)."""
    rules = {f"r{index}": {"inputs": {"months": "integer", "pause": "integer"}, "returns": "boolean",
                           "result": f"months > {index}"} for index in range(aliases + 1)}
    text = "r0:\n  inputs: &terms {months: integer, pause: integer}\n  returns: boolean\n  result: months > 0\n"
    text += "".join(f"r{index}:\n  inputs: *terms\n  returns: boolean\n  result: months > {index}\n"
                    for index in range(1, aliases + 1))
    answer = {"expected": candidates_of(rules)} if aliases <= 50 else COMPILE
    return dict(law="V7", call="fingerprints", label=f"{aliases} aliases to a collection", documents={"rules": text},
                **answer)


def text_not_meaning_lines():
    """P2: a fingerprint hashes the text, so forms of one meaning give each rule its own fingerprint."""
    forms = ["day > 0", "day > 0.0", "day >  0", "day > 0 and 'caf\u00e9' != ''", "day > 0 and 'caf\\xe9' != ''"]
    lines = []
    for index, result in enumerate(forms):
        rule = {"inputs": {"day": "integer"}, "returns": "boolean", "result": result}
        text = f"Same:\n  inputs: {{day: integer}}\n  returns: boolean\n  result: {double_quoted(result)}\n"
        lines.append(dict(law="V2", group="p2", call="fingerprints", label=f"one meaning written as form {index}",
                          documents={"rules": text}, expected={"Same": fingerprint(rule)}))
    if len({line["expected"]["Same"] for line in lines}) != len(forms):
        raise SystemExit("the forms of P2 must give distinct fingerprints")
    return lines
