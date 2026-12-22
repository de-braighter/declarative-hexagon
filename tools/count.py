#!/usr/bin/env python3
"""Counts the numbers that docs/concept.md calls measured. Run it from the root of the repository.

The rule: every line counts that is neither blank nor only a comment. Contracts that describe an
interface (OpenAPI, and AsyncAPI where it describes the messages) are written either way and are not
counted. An AsyncAPI file that only points to the contract of another application counts as declared.
"""
import glob
import os

PACKAGE = "/src/main/java/cloud/debraighter/"
JAVA = "java/examples" + PACKAGE
MODULES = ["core", "rest", "messages", "crud", "approval", "sql", "start"]


def lines(path):
    """The lines of a file that count, stripped."""
    kept, comment = [], False
    for line in open(path):
        text = line.strip()
        if path.endswith(".java"):
            if comment:
                comment = "*/" not in text
                continue
            if text.startswith("/*"):
                comment = "*/" not in text
                continue
            if not text or text.startswith("//"):
                continue
        elif not text or text.startswith("#"):
            continue
        kept.append(text)
    return kept


def count(paths):
    return sum(len(lines(path)) for path in paths)


def java(folder, prefix=""):
    return sorted(glob.glob(JAVA + folder + "/" + prefix + "*.java"))


def copied(paths, original_paths, renames):
    """How many lines of the files are lines of the originals with the names replaced."""
    originals = set()
    for path in original_paths:
        for line in lines(path):
            for old, new in renames:
                line = line.replace(old, new)
            originals.add(line)
    own = [line for path in paths for line in lines(path)]
    return sum(1 for line in own if line in originals), len(own)


def row(name, declared, usual):
    print(f"{name:14} declared {len(declared):2} files {count(declared):4} lines"
          f"   usual {len(usual):2} files {count(usual):4} lines")
    return declared, usual


receivers = ["sales", "warehouse", "billing"]
all_declared, all_usual = [], []
for name, declared, usual in [
    ("library", ["example/library/weave.yaml", JAVA + "hexagon/library/Library.java"], java("conventional/library")),
    ("desk", ["example/desk/weave.yaml", "example/desk/asyncapi.yaml"], java("conventional/desk")),
    ("master data",
     ["example/masterdata/catalog/weave.yaml"]
     + [f"example/masterdata/{r}/{f}" for r in receivers for f in ("weave.yaml", "asyncapi.yaml")],
     [p for system in ["catalog"] + receivers for p in java("conventional/masterdata/" + system)]),
]:
    row(name, declared, usual)
    all_declared += declared
    all_usual += usual
row("together", all_declared, all_usual)
skeleton = 0
for module in MODULES:
    size = count(glob.glob("java/" + module + PACKAGE + "**/*.java", recursive=True))
    skeleton += size
    print(f"  module {module:9} {size:4} lines")
print(f"skeleton {skeleton} lines, declared together with it {count(all_declared) + skeleton}")

print("\nprice list, the usual way")
library = "conventional/library"
print("  an application            ", count(java(library, "ApiException") + java(library, "HttpUtil")
                                            + java(library, "LibraryApplication")))
print("  a later application       ", count(java("conventional/masterdata/sales", "SalesApplication")))
members, books = count(java(library, "Member")), count(java(library, "Book"))
print("  a resource with CRUD      ", members)
print("  search and paging         ", books - members)
print("  a resource with states    ", count(java(library, "Loan")))
sales = java("conventional/masterdata/sales")
print("  a copy in another system  ", count(sales) - count(java("conventional/masterdata/sales", "SalesApplication")))
print("price list, declared")
print("  a copy in another system  ", len(lines("example/masterdata/sales/weave.yaml"))
      + len(lines("example/masterdata/sales/asyncapi.yaml")) - 3)

print("\ncopies")
same, total = copied(java(library, "Member"), java(library, "Book"), [("Book", "Member"), ("book", "member")])
print(f"  members from books: {same} of {total} lines, {100 * same // total} percent")
renames = [("LoanStatus", "PickupStatus"), ("Loan", "Pickup"), ("loans", "pickups"), ("loan", "pickup"),
           ("conventional.library", "conventional.desk")]
same, total = copied(java("conventional/desk", "Pickup"), java(library, "Loan"), renames)
print(f"  desk from loans: {same} of {total} lines, {100 * same // total} percent")
for other in receivers[1:]:
    renames = [("sales", other), ("Sales", other.capitalize())]
    same, total = copied(java("conventional/masterdata/" + other), sales, renames)
    print(f"  {other} from sales: {same} of {total} lines, {100 * same // total} percent")

# Projected from the price list and the measured examples: from when on a skeleton of your own is paid back.
def first(saved):
    n = 1
    while saved(n) < skeleton:
        n += 1
    return n


saved_by_masterdata = count(all_usual[-25:]) - count(all_declared[-7:])
one_more_system = count(sales) - 18
one_more_kind = (members + 3 * 4) - (1 + 4) + 3 * (163 - 15)
print("\npaid back")
print("  simple resources in one application       ", first(lambda n: 138 + n * (members - 1)))
print("  kinds of master data for three systems    ", first(lambda n: saved_by_masterdata + (n - 1) * one_more_kind))
print("  systems that copy one kind of master data ", first(lambda n: saved_by_masterdata + (n - 3) * one_more_system))
