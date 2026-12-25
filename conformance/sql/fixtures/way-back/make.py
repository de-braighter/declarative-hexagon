"""Writes the versions of the application that the cases of the way back (#100) start on one database.

Each version is a folder with a contract, a weave file and, where it has entries, its migrations. Run it from this
folder after a change: python3 make.py
"""
import copy
import json
import os

NAME = {"type": "string", "minLength": 1}
WARD = {"type": "string"}
STATUS = {"type": "string", "enum": ["active", "inactive"]}
# A line of an order stands in the contract's components, so that a check of a list follows its reference.
LINES = {"type": "array", "items": {"$ref": "#/components/schemas/Line"}}
LINE = {"type": "object", "properties": {"item": {"type": "string"}}}

SORTS = {"patients": ["name", "-name"], "orders": ["note", "-note"]}

BASE = {
    "patients": {"properties": {"name": NAME, "ward": WARD, "status": STATUS}, "required": ["name"], "tracked": False},
    "orders": {"properties": {"note": {"type": "string"}, "lines": LINES}, "required": [], "tracked": True},
}


def paths_of(name, tracked):
    schema = {"$ref": f"#/components/schemas/{name}"}
    body = {"required": True, "content": {"application/json": {"schema": schema}}}
    answer = {"description": "OK", "content": {"application/json": {"schema": schema}}}
    read = copy.deepcopy(answer)
    if_match = [{"name": "If-Match", "in": "header", "required": True, "schema": {"type": "string"}}] if tracked else []
    if tracked:
        read["headers"] = {"ETag": {"schema": {"type": "string"}}}
    collection = {
        "get": {"parameters": [{"name": "sort", "in": "query", "schema": {"type": "string", "enum": SORTS[name]}}],
                "responses": {"200": {"description": "OK", "headers": {"X-Total-Count": {"schema": {"type": "integer"}}},
                                       "content": {"application/json": {"schema": {"type": "array", "items": schema}}}}}},
        "post": {"requestBody": body, "responses": {"201": answer}},
    }
    item = {
        "parameters": [{"name": "id", "in": "path", "required": True, "schema": {"type": "string"}}],
        "get": {"responses": {"200": read}},
        "put": {"parameters": if_match, "requestBody": body, "responses": {"200": answer}},
        "delete": {"parameters": if_match, "responses": {"204": {"description": "Deleted"}}},
    }
    return {f"/{name}": collection, f"/{name}/{{id}}": item}


def contract_of(resources, line):
    paths, schemas = {}, {}
    for name, resource in resources.items():
        paths.update(paths_of(name, resource["tracked"]))
        properties = {"id": {"type": "string", "readOnly": True}, **resource["properties"]}
        schemas[name] = {"type": "object", "required": ["id", *resource["required"]], "properties": properties}
    schemas["Line"] = line
    return {"openapi": "3.1.0", "info": {"title": "Patients and orders", "version": "1.0.0"}, "paths": paths,
            "components": {"schemas": schemas}}


def version(folder, change=None, migrations=None, tables=None, about=""):
    resources = copy.deepcopy(BASE)
    line = copy.deepcopy(LINE)
    if change:
        change(resources, line)
    os.makedirs(folder, exist_ok=True)
    with open(os.path.join(folder, "openapi.yaml"), "w") as file:
        file.write(json.dumps(contract_of(resources, line), indent=2) + "\n")
    lines = ["# yaml-language-server: $schema=../../../../../schema/weave.schema.json", f"# {about}", "openapi: openapi.yaml"]
    if migrations:
        lines.append("migrations: migrations.yaml")
        with open(os.path.join(folder, "migrations.yaml"), "w") as file:
            file.write("".join(f"{json.dumps(name)}: {json.dumps(words)}\n" for name, words in migrations))
    lines += ["", "resources:"]
    for name in resources:
        table = (tables or {}).get(name)
        lines.append(f"  /{name}: {{ table: {table} }}" if table else f"  /{name}: {{}}")
    with open(os.path.join(folder, "weave.yaml"), "w") as file:
        file.write("\n".join(lines) + "\n")


def with_patient(name, schema=None, required=False, without=None):
    def change(resources, line):
        patients = resources["patients"]
        if without:
            del patients["properties"][without]
        if schema is not None:
            patients["properties"][name] = schema
        if required:
            patients["required"].append(name)
    return change


def both(*changes):
    def change(resources, line):
        for one in changes:
            one(resources, line)
    return change


COUNTRY = {"type": "string"}
FILL_COUNTRY = ("add the country", {"fill": {"patients.country": "CH"}})
RELEASE = ("release 3", {"keep": []})


def tracked(resources, line):
    resources["patients"]["tracked"] = True


def untracked_orders(resources, line):
    resources["orders"]["tracked"] = False


def more_inside(resources, line):
    line["properties"]["count"] = {"type": "integer"}


def items_of_any_kind(resources, line):
    line["properties"]["item"] = {"type": ["string", "integer"]}


def renamed_ward(resources, line):
    patients = resources["patients"]["properties"]
    patients["room"] = patients.pop("ward")


version("v1", about="The first version: patients and orders, without migrations.")
version("v2-fill", with_patient("country", COUNTRY, True), [FILL_COUNTRY], about="Every patient has a country.")
version("v3", with_patient("country", COUNTRY, True), [FILL_COUNTRY, RELEASE], about="Version 2 with one more entry.")
version("v2-rename", renamed_ward, [("the ward is a room", {"rename": {"patients.ward": "room"}})],
        about="The ward is called room.")
version("v2-rename-table", None, [("patients are people", {"rename": {"patients": "people"}})], {"patients": "people"},
        about="The table of the patients is called people.")
version("v2-drop", with_patient("ward", without="ward"), [("no ward", {"drop": ["patients.ward"]})],
        about="The ward is gone with its data.")
version("v2-values", with_patient("status", {"type": "string", "enum": ["active", "paused"]}),
        [("inactive is paused", {"values": {"patients.status": {"inactive": "paused"}}})], about="Inactive is now paused.")
version("v2-fill-invalid", with_patient("status", {"type": "string", "enum": ["active", "inactive", "archived"]}),
        [("archive the unknown", {"fill": {"patients.status": "archived"}})], about="A status that version 1 does not know.")
version("v2-fill-ward", None, [("release 2", {"keep": []}), ("every ward", {"fill": {"patients.ward": "none"}})], about="Every patient has a ward.")
version("v2-keep", None, [("release 2", {"keep": []})], about="An entry that changes nothing.")
version("v2-fill-drop", None, [FILL_COUNTRY, ("no country", {"drop": ["patients.country"]})],
        about="The country comes and goes again.")
version("v2-fill-values", with_patient("country", {"type": "string", "enum": ["CHE", "DEU"]}, True),
        [FILL_COUNTRY, ("three letters", {"values": {"patients.country": {"CH": "CHE"}}})], about="A country of three letters.")
version("v2-gone", with_patient("ward", without="ward"), [("release 2", {"keep": []})], about="The ward is given up, its data stays.")
version("v2-fill-lines", None, [("one line", {"fill": {"orders.lines": [{"item": "tea"}]}})],
        about="Every order has a line.")
version("v2-fill-lines-invalid", items_of_any_kind, [("a line of a number", {"fill": {"orders.lines": [{"item": 5}]}})],
        about="Every order has a line whose item version 1 does not take.")
version("v2-untracked", untracked_orders, [("release 2", {"keep": []})], about="Orders keep no revisions.")
version("v2-tracked", tracked, [("release 2", {"keep": []})], about="Patients keep revisions.")
version("v2-lines", more_inside, [("release 2", {"keep": []})], about="A line of an order has a count.")
version("v2-wide", with_patient("status", {"type": "string", "enum": ["active", "inactive", "archived"]}),
        [("release 2", {"keep": []})], about="A status more.")
version("v2-needs-ward", with_patient("ward", WARD, True), [("release 2", {"keep": []})], about="Every patient needs a ward.")
