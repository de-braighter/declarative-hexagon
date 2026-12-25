"""Writes cases.json, the shared cases of the chunk worker. Run it from this folder: python3 cases.py"""
import json
import random
import re

READING, PENDING, DONE = "READING", "FINAL_PENDING", "DONE"


def state(revision, phase, token, checkpoint=None, result=None):
    return {"revision": revision, "phase": phase, "token": token, "checkpoint": checkpoint, "result": result}


class Exact(str):
    """A number written with all its digits, which a float of Python would round."""


def article(identity, price):
    return {"id": identity, "price": price}


START = state(0, READING, "t0")
THREE = {
    "t0": {"items": [article("A", 1.001)], "next": "t1"},
    "t1": {"items": [article("B", 2.502)], "next": "t2"},
    "t2": {"items": [article("C", 2.502)], "next": None},
}
TWO = {
    "t0": {"items": [article("A", 1), article("B", 2)], "next": "t1"},
    "t1": {"items": [article("C", 3)], "next": None},
}


def case(name, steps, deliveries=THREE, rule="priceTotal", context=None, limit=1, start=START, input_name="articles"):
    return {
        "name": name,
        "rule": rule,
        "input": input_name,
        "context": context or {},
        "limit": limit,
        "start": start,
        "deliveries": deliveries,
        "steps": steps,
    }


STEP = {}
RUN = {"run": True}

CASES = [
    case("three pages, one step at a time, and a step once done", [STEP, STEP, STEP, STEP, STEP]),
    case("a run to the end", [RUN]),
    case("a run that asks for two items a page", [RUN], deliveries=TWO, limit=2),
    case("an empty delivery ends at once", [STEP, STEP], deliveries={"t0": {"items": [], "next": None}}),
    case("an empty page between two pages", [RUN], deliveries={
        "t0": {"items": [article("A", 1)], "next": "t1"},
        "t1": {"items": [], "next": "t2"},
        "t2": {"items": [article("B", 2)], "next": None},
    }),
    case("exact decimals add up without rounding until the end", [RUN], deliveries={
        "t0": {"items": [article("A", 0.1), article("B", 0.2)], "next": "t1"},
        "t1": {"items": [article("C", 0.105)], "next": None},
    }, limit=2),
    case("a price of many digits", [RUN], deliveries={
        "t0": {"items": [article("A", Exact("12345678901234567890.123456789"))], "next": None},
    }),
    case("thirds keep their fraction", [RUN], rule="priceThirds", context={"divisor": 3}, deliveries={
        "t0": {"items": [article("A", 1)], "next": "t1"},
        "t1": {"items": [article("B", 1)], "next": None},
    }),
    case("a request that fails without progress elsewhere", [{"request": "fails"}, STEP]),
    case("a request that fails after another worker went on", [
        {"request": "fails", "progress": state(2, READING, "t2", None)},
    ]),
    case("a request that fails while another worker stands at the same revision", [
        {"request": "fails", "progress": state(0, READING, "t9")},
    ]),
    case("a worker whose commit meets another worker's progress", [
        {"progress": state(1, READING, "t1", None)},
    ]),
    case("a commit whose answer was lost, then the next step", [{"commit": "lost"}, STEP, STEP]),
    case("a lost commit of the last page, then the finish", [STEP, STEP, {"commit": "lost"}, STEP]),
    case("a finish that fails, then again", [STEP, STEP, STEP, {"finish": "fails"}, STEP, STEP]),
    case("a delivery of another token", [{"deliver": {"token": "t7", "items": [], "next": None}}]),
    case("a delivery that names itself as the next", [{"deliver": {"items": [], "next": "t0"}}]),
    case("a limit of 0", [STEP], limit=0),
    case("the largest limit", [STEP], limit=2147483647),
    case("a limit one below the largest", [STEP], limit=2147483646),
    case("a context that holds the input", [STEP], context={"articles": []}),
    case("a stored revision below 0", [STEP], start=state(-1, READING, "t0")),
    case("a reading state with a result", [STEP], start=state(0, READING, "t0", None, "AQA=")),
    case("a pending state without a checkpoint", [STEP], start=state(3, PENDING, "t2", None, "AQA=")),
    case("a checkpoint of an unknown encoding", [STEP], start=state(1, READING, "t1", "AAAA")),
    case("a request that fails, and the store moves on again after the reload", [
        {"request": "fails", "progress": state(2, READING, "t2"), "later": state(3, READING, "t2")},
    ]),
    case("a request that fails, and the store moves only after the reload", [
        {"request": "fails", "later": state(5, READING, "t1")},
    ]),
    case("a revision past the exact integers of a double", [STEP], start=state(9007199254740993, READING, "t0")),
    case("the largest revision cannot take a step", [STEP], start=state(9223372036854775807, READING, "t2")),
    case("a last page one below the largest revision, then its finish", [STEP, STEP],
         start=state(9223372036854775806, READING, "t2")),
    case("a done state answers what it holds", [STEP, RUN], start=state(4, DONE, "t2", "AQA=", "AQA=")),
]

SEED = 20261225
GENERATED = 200
FAULTS = [
    {},
    {},
    {"request": "fails"},
    {"commit": "lost"},
    {"finish": "fails"},
    {"run": True},
]


def generated_deliveries(chance):
    pages = chance.randint(1, 4)
    deliveries = {}
    for page in range(pages):
        items = [article(f"{page}-{item}", Exact(price(chance))) for item in range(chance.randint(0, 3))]
        deliveries[f"t{page}"] = {"items": items, "next": f"t{page + 1}" if page + 1 < pages else None}
    return deliveries


def price(chance):
    whole = chance.choice(["0", "1", "7", "42", "123456789012345678901234567890"])
    return whole if chance.random() < 0.3 else whole + "." + str(chance.randint(0, 10**chance.randint(1, 12)))


def generated_step(chance, pages):
    fault = dict(chance.choice(FAULTS))
    if chance.random() < 0.15:
        fault["progress"] = state(chance.randint(0, 6), READING, f"t{chance.randint(0, pages - 1)}")
    return fault


def generated_cases():
    chance = random.Random(SEED)
    cases = []
    for number in range(GENERATED):
        deliveries = generated_deliveries(chance)
        steps = [generated_step(chance, len(deliveries)) for _ in range(chance.randint(1, 8))]
        if chance.random() < 0.5:
            steps.append(RUN)
        thirds = chance.random() < 0.3
        cases.append(case(
            f"generated {number}",
            steps,
            deliveries=deliveries,
            rule="priceThirds" if thirds else "priceTotal",
            context={"divisor": chance.randint(1, 9)} if thirds else None,
            limit=chance.randint(1, 3),
        ))
    return cases


CASES += generated_cases()


def exact_numbers(value):
    if isinstance(value, Exact):
        return {"__exact__": str(value)}
    if isinstance(value, dict):
        return {key: exact_numbers(member) for key, member in value.items()}
    if isinstance(value, list):
        return [exact_numbers(member) for member in value]
    return value


text = re.sub(r'\{\s*"__exact__": "([^"]+)"\s*\}', r"\1", json.dumps({"cases": exact_numbers(CASES)}, indent=2))
with open("cases.json", "w") as out:
    out.write(text + "\n")
