"""Random graphs of rules and their facts, for the laws K1 to K4 of COMPOSITIONS.md."""
from composition_graphs import KINDS, choice, quotient, rule, sum_of, term


def facts_of(chance, externals):
    """Integer facts in -6..6, so that ties, zeros and signs come often."""
    return {name: chance.randint(-6, 6) for name, _ in externals}


def body_of(chance, names):
    """A sum of one to three terms of the names; at times a quotient or a choice around it."""
    picked = chance.sample(names, min(len(names), chance.randint(1, 3)))
    body = sum_of([term(name, chance.choice([1, 1, 2, -1, -3])) for name in picked], chance.randint(-3, 3))
    shape = chance.random()
    if shape < 0.25:
        divisor = chance.choice(names)
        body = quotient(body, sum_of([term(divisor, 1)], chance.choice([0, 0, 1, -1])))
    elif shape < 0.45:
        other = sum_of([term(chance.choice(names), 1)], chance.randint(-2, 2))
        body = choice(chance.choice(names), chance.randint(-3, 3), body, other)
    return body


def graph_of(chance, size, external_count):
    """A graph of `size` rules over `external_count` facts. The last rule is the root and reads every rule that
    nothing else reads, so every rule is reachable; each fact is read by some rule, so none is unused."""
    externals = [(f"f{index}", chance.choice(KINDS)) for index in range(external_count)]
    kinds = dict(externals)
    rules = []
    unread = {name for name, _ in externals}
    unread_rules = []
    for index in range(size):
        name = f"r{index}"
        is_root = index == size - 1
        known = [fact for fact, _ in externals] + [item["name"] for item in rules]
        wanted = chance.sample(known, min(len(known), chance.randint(1, 3)))
        if is_root:
            wanted = sorted(set(wanted) | set(unread_rules) | unread)
        elif unread and chance.random() < 0.6:
            wanted = sorted(set(wanted) | {min(unread)})
        inputs = [(input_name, kinds[input_name]) for input_name in wanted]
        chance.shuffle(inputs)
        guard = None
        if chance.random() < 0.15:
            guard = (chance.choice(wanted), chance.randint(-5, 2))
        returns = None if is_root and chance.random() < 0.3 else chance.choice(KINDS)
        rules.append(rule(name, inputs, body_of(chance, wanted), returns, guard))
        kinds[name] = returns
        unread -= set(wanted)
        unread_rules = [item for item in unread_rules if item not in wanted] + ([] if is_root else [name])
    return externals, rules
