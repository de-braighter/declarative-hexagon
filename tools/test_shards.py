#!/usr/bin/env python3
"""Splits the Java test classes into shards that CI runs side by side, and checks that every class ran.

Run it from the root of the repository.

  python3 tools/test_shards.py list <shards> <shard>   prints the classes of one shard, for -Dtest
  python3 tools/test_shards.py check <reports>         fails unless each class ran in exactly one shard
  python3 tools/test_shards.py times <reports>         writes the measured seconds into the times file

A test class is every file that Surefire's default includes name in a folder src/test/java. The
shards are filled longest first, by the seconds of the times file, so they end at about the same
time. A class the file does not know yet counts as DEFAULT_SECONDS: the split stays complete
without the file, only less even. <reports> holds one folder per shard with its Surefire reports.
"""
import glob
import json
import os
import re
import sys

TIMES = "tools/test-times.json"
DEFAULT_SECONDS = 10.0
# Surefire's default includes: Test*, *Test, *Tests and *TestCase.
TEST_CLASS = re.compile(r"^(Test\w*|\w*Test|\w*Tests|\w*TestCase)\.java$")
# A report names the class with its package, and a nested class after a $.
REPORT = re.compile(r"^TEST-(?:[\w.]+\.)?(\w+)(?:\$[\w$]+)?\.xml$")
TESTCASE_SECONDS = re.compile(r'<testcase [^>]*time="([0-9.]+)"')


def test_classes():
    """The simple names of the test classes, sorted; two classes of one name would share a shard."""
    names = [os.path.basename(path)[: -len(".java")]
             for path in glob.glob("java/**/src/test/java/**/*.java", recursive=True)
             if TEST_CLASS.match(os.path.basename(path))]
    doubles = sorted({name for name in names if names.count(name) > 1})
    if doubles:
        sys.exit("two test classes share a name, so -Dtest cannot tell them apart: " + ", ".join(doubles))
    return sorted(names)


def seconds_by_class():
    """The measured seconds of each class, or none where the times file is missing."""
    if not os.path.exists(TIMES):
        return {}
    with open(TIMES) as file:
        return json.load(file)


def shards_of(classes, count):
    """The classes in count shards, the longest first into the shard that ends soonest."""
    seconds = seconds_by_class()
    shards = [{"seconds": 0.0, "classes": []} for _ in range(count)]
    for name in sorted(classes, key=lambda name: (-seconds.get(name, DEFAULT_SECONDS), name)):
        soonest = min(shards, key=lambda shard: shard["seconds"])
        soonest["classes"].append(name)
        soonest["seconds"] += seconds.get(name, DEFAULT_SECONDS)
    return shards


def print_shard(count, index):
    """Prints the classes of shard index (from 1) as the comma-separated list that -Dtest takes."""
    shard = shards_of(test_classes(), count)[index - 1]
    print(",".join(sorted(shard["classes"])))


def reported_classes(folder):
    """The simple names of the classes that the Surefire reports in folder name."""
    files = glob.glob(os.path.join(folder, "**", "TEST-*.xml"), recursive=True)
    return [REPORT.match(os.path.basename(path)).group(1) for path in files]


def check(reports):
    """Exits with the problems unless every test class ran in exactly one shard."""
    runs = [name for folder in sorted(glob.glob(os.path.join(reports, "*"))) for name in set(reported_classes(folder))]
    classes = test_classes()
    missing = [name for name in classes if name not in runs]
    twice = sorted({name for name in runs if runs.count(name) > 1})
    problems = [f"{name} ran in no shard" for name in missing] + [f"{name} ran in more than one shard" for name in twice]
    if problems:
        sys.exit("\n".join(problems))
    print(f"each of the {len(classes)} test classes ran in exactly one shard")


def report_seconds(path):
    """The seconds of all test cases of one report, nested classes included."""
    with open(path) as file:
        return sum(float(seconds) for seconds in TESTCASE_SECONDS.findall(file.read()))


def write_times(reports):
    """Writes the seconds that the reports measured into the times file."""
    seconds = {}
    for path in glob.glob(os.path.join(reports, "**", "TEST-*.xml"), recursive=True):
        name = REPORT.match(os.path.basename(path)).group(1)
        seconds[name] = round(seconds.get(name, 0.0) + report_seconds(path), 1)
    with open(TIMES, "w") as file:
        json.dump(dict(sorted(seconds.items())), file, indent=2)
        file.write("\n")


def main(arguments):
    command = arguments[0] if arguments else ""
    if command == "list" and len(arguments) == 3:
        print_shard(int(arguments[1]), int(arguments[2]))
    elif command == "check" and len(arguments) == 2:
        check(arguments[1])
    elif command == "times" and len(arguments) == 2:
        write_times(arguments[1])
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main(sys.argv[1:])
