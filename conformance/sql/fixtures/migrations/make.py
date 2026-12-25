"""Writes the versions of the application of requests that the cases of migrations start, and the cases themselves.

The cases follow java/examples/.../MigrationTest.java: each starts versions of one application of requests and people
on one database, in order. Each version is a folder with a contract, a weave file and its migrations. The cases are
those of conformance/sql/cases.json whose name starts with "migrations: "; this script replaces them.
Run it from this folder after a change: python3 make.py
"""
import copy
import json
import os
import shutil

HERE = os.path.dirname(os.path.abspath(__file__))
CASES = os.path.join(HERE, "..", "..", "cases.json")
ROOT = "conformance/sql/fixtures/migrations"
PREFIX = "migrations: "
UNTIL = "#107 step 2"

LINES = ("{ type: array, items: { type: object, required: [sku], additionalProperties: false,"
         " properties: { sku: { type: string }, colour: { type: string } } } }")


class Version:
    """As MigrationTest's Version: the properties of the requests and the people, and the weave file around them."""

    def __init__(self):
        self.requests = {"title": "{ type: string }", "days": "{ type: integer }",
                         "status": "{ type: string, enum: [open, waiting, done], default: open }",
                         "note": "{ type: string }"}
        self.people = {"name": "{ type: string }"}
        self.required = ["title"]
        self.path = "/requests"
        self.tagged = False
        self.entries = []
        self.id_column = "id"
        self.signed_in = False

    def copy(self):
        return copy.deepcopy(self)

    def with_(self, name, schema):
        self.requests[name] = schema
        return self

    def without(self, name):
        del self.requests[name]
        return self

    def requires(self, name):
        self.required.append(name)
        return self

    def at(self, path):
        self.path = path
        return self

    def without_people(self):
        self.people = {}
        return self

    def tagged_(self):
        self.tagged = True
        return self

    def migrations(self, *entries):
        self.entries = list(entries)
        return self

    def id_in(self, column):
        self.id_column = column
        return self

    def with_sign_in(self):
        self.signed_in = True
        return self

    def write(self, folder):
        os.makedirs(folder, exist_ok=True)
        with open(os.path.join(folder, "openapi.yaml"), "w") as file:
            file.write(self.contract())
        with open(os.path.join(folder, "migrations.yaml"), "w") as file:
            file.write("".join(entry + "\n" for entry in self.entries))
        people = ", /people: {}" if self.people else ""
        with open(os.path.join(folder, "weave.yaml"), "w") as file:
            file.write(f"openapi: openapi.yaml\nmigrations: migrations.yaml\n"
                       f"resources: {{ {self.path}: {{ columns: {{ id: {self.id_column} }} }}{people} }}\n")

    def contract(self):
        paths = paths_of(self.path, "Request", self.tagged, "title")
        schemas = schema_of("Request", self.requests, self.required)
        if self.people:
            paths += paths_of("/people", "Person", False, "name")
            schemas += schema_of("Person", self.people, ["name"])
        security = "security: [ { signIn: [] } ]\n" if self.signed_in else ""
        schemes = "  securitySchemes: { signIn: { type: http, scheme: bearer } }\n" if self.signed_in else ""
        return ("openapi: 3.1.0\ninfo: { title: Requests, version: 1.0.0 }\n" + security + "paths:\n" + paths
                + "components:\n" + schemes + "  schemas:\n" + schemas)


def schema_of(name, properties, required):
    lines = [f"    {name}:", "      type: object", f"      required: [id, {', '.join(required)}]", "      properties:",
             "        id: { type: string, readOnly: true }"]
    lines += [f"        {property}: {schema}" for property, schema in properties.items()]
    return "\n".join(lines) + "\n"


def paths_of(path, name, tagged, sort):
    """As MigrationTest's paths, with a sort of the list by title or name, so that a list has one order."""
    ref = f'{{ $ref: "#/components/schemas/{name}" }}'
    headers = "headers: { ETag: { schema: { type: string } } }, " if tagged else ""
    match = "\n      parameters: [ { name: If-Match, in: header, required: true, schema: { type: string } } ]" if tagged else ""
    return (f"  {path}:\n"
            f"    get:\n"
            f"      parameters: [ {{ name: sort, in: query, schema: {{ type: string, enum: [{sort}] }} }} ]\n"
            f"      responses: {{ \"200\": {{ description: OK, content: {{ application/json: {{ schema: {{ type: array, items: {ref} }} }} }} }} }}\n"
            f"    post:\n"
            f"      requestBody: {{ required: true, content: {{ application/json: {{ schema: {ref} }} }} }}\n"
            f"      responses: {{ \"201\": {{ description: OK, content: {{ application/json: {{ schema: {ref} }} }} }} }}\n"
            f"  {path}/{{id}}:\n"
            f"    parameters: [ {{ name: id, in: path, required: true, schema: {{ type: string }} }} ]\n"
            f"    get: {{ responses: {{ \"200\": {{ {headers}description: OK, content: {{ application/json: {{ schema: {ref} }} }} }} }} }}\n"
            f"    put:{match}\n"
            f"      requestBody: {{ required: true, content: {{ application/json: {{ schema: {ref} }} }} }}\n"
            f"      responses: {{ \"200\": {{ description: OK, content: {{ application/json: {{ schema: {ref} }} }} }} }}\n")


def version():
    return Version()


class Case:
    """One case: the versions it starts, in order, and the requests between them."""

    def __init__(self, name):
        self.name = name
        self.slug = name
        self.versions = []
        self.steps = []
        self.first = None

    def folder_of(self, version_):
        for position, known in enumerate(self.versions):
            if known.contract() == version_.contract() and known.entries == version_.entries \
                    and known.path == version_.path and known.id_column == version_.id_column:
                return position
        self.versions.append(version_.copy())
        return len(self.versions) - 1

    def weave(self, version_):
        return f"{ROOT}/{slug_of(self.name)}/v{self.folder_of(version_)}/weave.yaml"

    def start(self, version_):
        if self.first is None:
            self.first = self.weave(version_)
        else:
            self.steps.append({"start": self.weave(version_)})
        return self

    def request(self, method, path, body=None, headers=None):
        request = {"method": method, "path": path}
        if body is not None:
            request["body"] = json.dumps(body, separators=(",", ":"))
        if headers:
            request["headers"] = headers
        self.steps.append({"request": request})
        return self

    def tables(self):
        self.steps.append({"tables": True})
        return self

    def given(self, version_=None):
        """The first version with three requests and a person, as MigrationTest's given."""
        version_ = version_ or version()
        self.start(version_)
        for body in ({"title": "Alps", "days": 3, "status": "waiting", "note": "by train"},
                     {"title": "Sea", "days": 10, "status": "open"}, {"title": "Home", "status": "done", "note": "quiet"}):
            self.request("POST", version_.path, body)
        return self.request("POST", "/people", {"name": "Ada"})

    def run(self, version_):
        """Starts the version and lists the requests by their title."""
        return self.start(version_).request("GET", f"{version_.path}?sort=title")

    def case(self):
        return {"name": PREFIX + self.name, "javaOnlyUntil": UNTIL, "weave": self.first, "steps": self.steps}


def slug_of(name):
    return "".join(sign if sign.isalnum() else "-" for sign in name.lower()).strip("-")[:60].strip("-")


CASE_LIST = []


def case(name):
    made = Case(name)
    CASE_LIST.append(made)
    return made


# The cases, in the order of MigrationTest.

case("a new optional property is empty").given().run(version().with_("place", "{ type: string }"))

urgent = version().with_("priority", "{ type: integer }").requires("priority")
case("a new required property takes its default or asks").given() \
    .start(urgent) \
    .start(version().with_("priority", "{ type: string }").requires("priority")
           .migrations("say it: { fill: { requests.priority: 5 } }")) \
    .run(urgent.copy().migrations("say it: { fill: { requests.priority: 5 } }"))

case("a default needs no word").given() \
    .run(version().with_("priority", "{ type: string, default: low }").requires("priority"))


def given_lines(made):
    made.given()
    made.start(version().with_("lines", LINES))
    made.request("POST", "/requests", {"title": "Zoo", "lines": [{"sku": "A", "colour": "red"}, {"sku": "B", "colour": "blue"}]})
    return made.request("POST", "/requests", {"title": "Zug", "lines": []})


given_lines(case("a list follows the contract as a whole")) \
    .run(version().with_("lines", LINES)) \
    .start(version().with_("lines", "{ type: string }")) \
    .start(version().with_("lines", LINES.replace("[sku]", "[sku, size]").replace("colour", "size"))) \
    .start(version().with_("note", LINES)) \
    .start(version().with_("positions", LINES)) \
    .run(version().with_("lines", LINES.replace(", colour: { type: string }", ""))) \
    .run(version().with_("positions", LINES).migrations("say it: { rename: { requests.lines: positions } }")) \
    .tables()

case("a new required list is filled").given() \
    .start(version().with_("lines", LINES).requires("lines")) \
    .start(version().with_("lines", LINES).migrations("say it: { fill: { requests.lines: none } }")) \
    .start(version().with_("title", "{ type: string }").migrations("say it: { fill: { requests.note: [ 1 ] } }")) \
    .run(version().with_("lines", LINES.replace("{ type: array,", "{ type: array, default: [],")).requires("lines"))

case("an entry fills a list").given() \
    .run(version().with_("lines", LINES).requires("lines").migrations("say it: { fill: { requests.lines: [ { sku: A } ] } }"))

wide = version().with_("days", "{ type: number }")
case("a whole number may become a number and nothing else").given() \
    .start(version().with_("days", "{ type: string }")) \
    .run(wide).request("POST", "/requests", {"title": "Zoo", "days": 2.5}).run(wide).tables()

case("what the contract gives up stays and comes back only on a word").given() \
    .start(version().without("note")).tables() \
    .start(version()) \
    .run(version().migrations("again: { keep: [requests.note] }"))

case("dropped data does not come back").given() \
    .start(version().without("note")) \
    .run(version().migrations("again: { drop: [requests.note] }")).tables()

renamed = version().without("days").with_("duration", "{ type: integer }")
case("a new name is a rename only on a word").given() \
    .start(renamed) \
    .run(renamed.copy().migrations("shorter: { rename: { requests.days: duration } }")).tables()

other = version().without("days").with_("duration", "{ type: integer }").migrations("other: { keep: [requests.days] }")
case("what is not a rename stays").given().run(other).run(other).tables()

case("a resource may take another name").given() \
    .start(version().at("/leaves")) \
    .run(version().at("/leaves").migrations("leaves: { rename: { requests: leaves } }"))

case("a resource may go").given() \
    .start(version().without_people()).tables() \
    .start(version()) \
    .start(version().without_people().migrations("alone: { drop: [people] }")).tables()

case("a resource may come").start(version().without_people()) \
    .start(version()).request("POST", "/people", {"name": "Ada"})

fewer = version().with_("status", "{ type: string, enum: [open, done], default: open }")
case("a word of a list may go when nobody uses it any more").given() \
    .start(fewer) \
    .run(fewer.copy().migrations("nobody waits: { values: { requests.status: { waiting: open } } }"))

case("names and values may change places").given() \
    .start(version().migrations("fill: { fill: { requests.note: none } }",
                                "swap: { rename: { requests.title: note, requests.note: title },"
                                " values: { requests.status: { open: done, done: open } } }")) \
    .request("GET", "/requests?sort=title")

shorter = version().with_("title", "{ type: string, maxLength: 3 }")
case("a limit that rows break is only reported").given().run(shorter).run(shorter)

FILL = "priority: { fill: { requests.priority: high } }"
RENAME = "urgency: { rename: { requests.priority: urgency }, values: { requests.urgency: { high: now } } }"
second = version().with_("priority", "{ type: string }").requires("priority").migrations(FILL)
third = version().with_("urgency", "{ type: string, enum: [now, later] }").requires("urgency").migrations(FILL, RENAME)
case("a jump over a version ends as the steps").given().start(second).run(third).tables()
case("a jump over a version ends as the steps, in one start").given().run(third).tables()

FIRST = "first: { fill: { requests.note: none } }"
case("what has run stays in the file").given() \
    .start(version().migrations(FIRST)) \
    .start(version().migrations("first: { fill: { requests.note: nothing } }")) \
    .start(version().migrations("before: { fill: { requests.days: 1 } }", FIRST)) \
    .start(version()) \
    .run(version().migrations(FIRST, "next: { fill: { requests.days: 1 } }"))

case("nothing changes under a running application").start(version()) \
    .start(version().with_("place", "{ type: string }"))
CASE_LIST[-1].steps[-1]["beside"] = True
CASE_LIST[-1].start(version())
CASE_LIST[-1].steps[-1]["beside"] = True

nullable = version().with_("end", '{ type: [string, "null"] }').requires("end")
case("nothing is a value where the contract says so").start(nullable) \
    .request("POST", "/requests", {"title": "Alps", "end": None}) \
    .run(nullable.copy().with_("place", "{ type: string }"))

case("the id of an empty table may take another column").start(version()) \
    .given(version().id_in("request_id")) \
    .start(version()) \
    .run(version().id_in("request_id")).tables()

case("an empty column from before is new again").start(version().with_("remark", "{ type: string }")) \
    .given() \
    .start(version().without("note").with_("remark", "{ type: string }"))

half = version().with_("status", "{ type: string, enum: [open, done], default: open }") \
    .migrations("home: { fill: { people.home: Bern } }")
half.people["home"] = "{ type: string }"
case("one refusal keeps everything as it was").given().start(half).tables()

third_new = version().with_("urgency", "{ type: string }").migrations(
    "priority: { fill: { requests.priority: high } }", "urgency: { rename: { requests.priority: urgency } }",
    "days: { fill: { requests.days: 1 } }")
case("a new database has nothing to catch up with").start(third_new).tables().given(third_new).run(third_new)

case("a start without a sign-in changes nothing").given() \
    .start(version().without("note").with_("remark", "{ type: string }")
           .migrations("name: { rename: { requests.note: remark } }").with_sign_in()) \
    .tables().run(version())

case("nothing as a default is no word").given() \
    .run(version().with_("end", '{ type: [string, "null"], default: null }').requires("end")
         .with_("rest", '{ type: [integer, "null"], default: null }').requires("rest"))

nextLeaves = version().at("/leaves").without("note").with_("remark", "{ type: string }")
case("an empty place from before takes the data").start(version().at("/leaves").with_("remark", "{ type: string }")) \
    .given(version().with_("remark", "{ type: string }")) \
    .start(version()) \
    .start(nextLeaves) \
    .run(nextLeaves.copy().migrations("name: { rename: { requests: leaves, leaves.note: remark } }")).tables()

case("a jump fills a whole number with a number").given() \
    .run(version().with_("days", "{ type: number }").migrations("days: { fill: { requests.days: 2.5 } }"))

case("a jump renames onto an empty column").given(version().with_("remark", "{ type: string }")) \
    .run(version().without("note").with_("remark", "{ type: string }").migrations("name: { rename: { requests.note: remark } }"))

case("a jump renames onto an empty table").start(version()).request("POST", "/requests", {"title": "Alps"}) \
    .start(version().without_people().at("/people").migrations("name: { rename: { requests: people } }")) \
    .request("GET", "/people?sort=title")

case("an empty column from before can be filled").given(version().with_("priority", "{ type: string }")) \
    .start(version()) \
    .run(version().with_("priority", "{ type: integer }").requires("priority")
         .migrations("priority: { fill: { requests.priority: 5 } }"))

case("what may be nothing can be dropped").given().start(version().without("note")) \
    .run(version().with_("note", '{ type: [string, "null"] }').requires("note").migrations("note: { drop: [requests.note] }"))

first_home = version()
first_home.people["home"] = "{ type: string }"
next_home = version().migrations("home: { fill: { people.home: Bern } }")
next_home.people["home"] = "{ type: string }"
case("a table that comes back is one question").given(first_home).start(version().without_people()).start(next_home)

tagged = version().tagged_()
filled = version().tagged_().migrations("fill: { fill: { requests.days: 1 } }")
made = case("a tag from before a migration is too old").given(tagged)
made.request("GET", "/requests/{0}").start(filled) \
    .request("PUT", "/requests/{0}", {"title": "New", "status": "open"}, {"If-Match": "{etag}"})

made = case("a tag from before a column came back is too old").given(tagged)
made.start(version().tagged_().without("note")).request("GET", "/requests/{0}") \
    .start(version().tagged_().migrations("back: { keep: [requests.note] }")) \
    .request("PUT", "/requests/{0}", {"title": "New", "status": "open"}, {"If-Match": "{etag}"}) \
    .request("GET", "/requests/{0}")

made = case("a tag stays too old when tables change places").given(tagged)
made.request("GET", "/requests/{0}") \
    .start(version().tagged_().at("/leaves").migrations("fill: { fill: { requests.days: 1 } }",
                                                         "swap: { rename: { requests: people, people: requests } }",
                                                         "name: { rename: { people: leaves, requests: people } }")) \
    .request("PUT", "/leaves/{0}", {"title": "New", "status": "open"}, {"If-Match": "{etag}"})


def written():
    for made_case in CASE_LIST:
        folder = os.path.join(HERE, slug_of(made_case.name))
        shutil.rmtree(folder, ignore_errors=True)
        for position, version_ in enumerate(made_case.versions):
            version_.write(os.path.join(folder, f"v{position}"))
    with open(CASES) as file:
        cases = json.load(file)
    kept = [one for one in cases["cases"] if not one["name"].startswith(PREFIX)]
    cases["cases"] = kept + [made_case.case() for made_case in CASE_LIST]
    with open(CASES, "w") as file:
        file.write(json.dumps(cases, indent=2, ensure_ascii=False) + "\n")


written()
