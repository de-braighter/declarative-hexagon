"""Draws versioned libraries as data and computes their answers from the drawn trees (VERSIONS.md §4).

A condition is a list of comparisons joined by `and`; a comparison is (names, operator, limit), where the names are
summed. A selector is a list of thresholds: the first label whose threshold the day stays below, else the last."""
import operator

OPERATORS = {"<": operator.lt, "<=": operator.le, ">": operator.gt, ">=": operator.ge, "==": operator.eq}
TERMS = ["months", "pause", "amount", "count"]
LABEL_POOLS = [["A", "B", "C"], ["V1", "V2", "V3", "V4"], ["Old", "New"], ["Only"], ["__proto__", "constructor", "valueOf"]]
FACT_LOW, FACT_HIGH = -5, 250
# Raw U+007F and U+FFFF are refused in a document, so they reach a scalar as escapes of the rule language only. A lone
# surrogate reaches it by an escape of YAML's double quotes. An astral character is one code point here.
TEXTS = ["\u00e9", "\u00fc", "\ufffd", "\U0001F600", "\\x7f", "\\uffff", '\\"', "\\\\", "\ud800"]


def comparison_text(comparison):
    names, symbol, limit = comparison
    return f"{' + '.join(names)} {symbol} {limit}"


def condition_text(condition):
    return " and ".join(comparison_text(comparison) for comparison in condition)


def holds(condition, facts):
    return all(OPERATORS[symbol](sum(facts[name] for name in names), limit) for names, symbol, limit in condition)


def draw_comparison(chance, terms, low=0, high=200):
    names = chance.sample(terms, chance.randint(1, min(2, len(terms))))
    return (names, chance.choice(list(OPERATORS)), chance.randint(low, high))


def draw_condition(chance, terms):
    return [draw_comparison(chance, terms) for _ in range(chance.randint(1, 2))]


def draw_guard(chance, terms):
    """A guard that most drawn facts meet: a sum at least a low limit, so a run fails it about one time in eight."""
    return [(chance.sample(terms, 1), chance.choice([">=", ">"]), chance.randint(-5, 25))]


def selector_text(labels, thresholds, variable):
    text = f"'{labels[-1]}'"
    for label, threshold in reversed(list(zip(labels, thresholds))):
        text = f"'{label}' if {variable} < {threshold} else {text}"
    return text


def selected(labels, thresholds, day):
    for label, threshold in zip(labels, thresholds):
        if day < threshold:
            return label
    return labels[-1]


class Library:
    """A drawn selector with its versions, and the extra rules a document may hold beside them."""

    def __init__(self, chance, text_literal=False):
        self.terms = chance.sample(TERMS, chance.randint(1, 3))
        self.labels = list(chance.choice(LABEL_POOLS))
        self.thresholds = sorted(chance.sample(range(0, 220), len(self.labels) - 1))
        self.shared = chance.choice(self.terms) if chance.random() < 1 / 3 else None
        self.orders = {label: chance.sample(self.terms, len(self.terms)) for label in self.labels}
        self.selector_guard = chance.random() < 0.5
        self.guards = {label: draw_guard(chance, self.terms) if chance.random() < 0.6 else None
                       for label in self.labels}
        self.results = {label: draw_condition(chance, self.terms) for label in self.labels}
        self.literal = chance.choice(TEXTS) if text_literal else None
        self.extras = chance.sample(["total", "note", "check"], chance.randint(0, 2))

    def selector_inputs(self):
        inputs = {"day": "integer"}
        if self.shared:
            inputs[self.shared] = "integer"
        return inputs

    def selector(self):
        rule = {"inputs": self.selector_inputs()}
        if self.selector_guard:
            rule["guard"] = "day >= 0"
        rule["returns"] = list(self.labels)
        rule["result"] = selector_text(self.labels, self.thresholds, "day")
        return rule

    def version(self, label):
        rule = {"inputs": {name: "integer" for name in self.orders[label]}}
        if self.guards[label]:
            rule["guard"] = condition_text(self.guards[label])
        rule["returns"] = "boolean"
        result = condition_text(self.results[label])
        if self.literal and label == self.labels[0]:
            result = f"{result} and '{self.literal}' != ''"
        rule["result"] = result
        return rule

    def extra(self, name):
        if name == "total":
            return {"inputs": {name: "integer" for name in self.terms}, "returns": "integer",
                    "result": " + ".join(self.terms)}
        if name == "note":
            return {"inputs": {"day": "integer"}, "result": "day + 1"}
        return {"inputs": {"day": "integer"}, "returns": ["Yes", "No"], "result": "'Yes' if day > 0 else 'No'"}

    def rules(self):
        rules = {"pick": self.selector()}
        rules.update({label: self.version(label) for label in self.labels})
        rules.update({name: self.extra(name) for name in self.extras})
        return rules

    def run(self, facts):
        """The answer's version and verdict, or the stage at which the run fails."""
        if self.selector_guard and facts["day"] < 0:
            return None
        label = selected(self.labels, self.thresholds, facts["day"])
        guard = self.guards[label]
        if guard and not holds(guard, facts):
            return None
        return label, holds(self.results[label], facts)

    def fact_order(self):
        """The selector's inputs, then the first label's inputs that the selector lacks, as Java binds them."""
        names = list(self.selector_inputs())
        return names + [name for name in self.orders[self.labels[0]] if name not in names]


def draw_facts(chance, library):
    """Facts in a drawn order, so a port that answers them in the order it got them differs from P9's order."""
    names = library.fact_order()
    chance.shuffle(names)
    return {name: chance.randint(FACT_LOW, FACT_HIGH) for name in names}


def fails_unselected(library, facts):
    """Whether a version that the selector does not choose would fail its guard, while the run still answers."""
    if library.run(facts) is None:
        return False
    label = selected(library.labels, library.thresholds, facts["day"])
    return any(library.guards[other] and not holds(library.guards[other], facts)
               for other in library.labels if other != label)


KINDS_OF_RUN = {
    "a guard fails in the selector or the selected version": lambda library, facts: library.run(facts) is None,
    "an unselected version would fail its guard, and the run answers": fails_unselected,
}


def facts_of_kind(chance, library, kind, tries=400):
    """Drawn facts of one kind of run, or None when the library cannot give it in the tries."""
    for _ in range(tries):
        facts = draw_facts(chance, library)
        if KINDS_OF_RUN[kind](library, facts):
            return facts
    return None
