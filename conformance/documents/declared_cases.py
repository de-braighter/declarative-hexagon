"""Writes the shared cases of the documents that a weave file names into declared-cases.json.

Each case is a contract, a file of documents and some items. Both builds must find the same problems, or answer the
same models. The answers lie in declared-answers.json, which the Java build writes; see the README of this folder.
"""
import json

LEAST = {'id': '1', 'name': 'Ada'}
FULL = {
    'id': '2', 'name': '<b>Bea</b> & Co', 'total': 1234.5, 'day': '2026-02-28', 'password': 'hidden', 'e-mail': 'b@example.org',
    'customer': {'name': 'Cy', 'more': 'kept'}, 'lines': [{'text': 'Paper', 'amount': 2}, {'text': 'Ink'}, {}],
    'tags': ['red', 'blue'], 'beside': True,
}
TEXT = {'type': 'string'}
LINE = {'type': 'object', 'properties': {'text': TEXT}}
THING = {
    'type': 'object',
    'required': ['id', 'name'],
    'properties': {
        'id': {'type': 'string', 'readOnly': True},
        'name': TEXT,
        'total': {'type': 'number'},
        'day': {'type': 'string', 'format': 'date'},
        'password': {'type': 'string', 'writeOnly': True},
        'e-mail': TEXT,
        'customer': {'type': 'object', 'properties': {'name': TEXT}},
        'lines': {'type': 'array', 'items': {'type': 'object', 'properties': {'text': TEXT, 'amount': {'type': 'number'}}}},
        'tags': {'type': 'array', 'items': TEXT},
    },
}


def contract(schemas, types=()):
    thing = {'$ref': '#/components/schemas/Thing'}
    answer = {'description': 'OK', 'content': {'application/json': {'schema': thing}, **{one: {} for one in types}}}
    things = {'description': 'OK', 'content': {'application/json': {'schema': {'type': 'array', 'items': thing}}}}
    body = {'required': True, 'content': {'application/json': {'schema': thing}}}
    identity = {'name': 'id', 'in': 'path', 'required': True, 'schema': TEXT}
    return {
        'openapi': '3.1.0',
        'info': {'title': 'Things', 'version': '1.0.0'},
        'paths': {
            '/things': {'get': {'responses': {'200': things}}, 'post': {'requestBody': body, 'responses': {'201': answer}}},
            '/things/{id}': {'parameters': [identity], 'get': {'responses': {'200': answer}}},
        },
        'components': {'schemas': schemas},
    }


def case(name, documents, schemas=None, items=(LEAST, FULL), types=()):
    return {'name': name, 'contract': contract(schemas or {'Thing': THING}, types), 'documents': documents, 'items': list(items)}


def entry(definition):
    return 'documents:\n  /things:\n' + ''.join(f'    {line}\n' for line in definition.split('\n'))


# A definition per case, which a build takes or refuses.
DEFINITIONS = [
    "body: '{customer.name}'",
    'body:\n  - table: lines',
    "body:\n  - each: lines\n    text: '{text}'",
    'body:\n  - if: total\n    body:\n      - if: total > 100\n        text: Much',
    'title: Only a title',
    'page: { landscape: true }',
    "footer: '{title} | | {page} / {pages}'\nbody: x",
    "body: '{name} {total | money} {day | date}'",
    'body:\n  - table: lines\n    columns: { Text: text, Amount: amount | number }\n    totals: { Amount: total | number }',
    "body:\n  - each: tags\n    text: '- {value}'",
    'theme: { locale: de-CH }\nbody:\n  - fields: { Total: total | money, Day: day | date }',
    'body:\n  - if: total > 100\n    text: Much',
    'body:\n  - table: lines\n    columns: { A: amount }\n    totals: { B: total }',
    'body:\n  - row: [a, b]\n    widths: [1]',
    'body:\n  - fields: { Name: name }\n    align: right',
    "body:\n  - row: ['---', b]",
    "header: 'a | b | c | d'\nbody: x",
    'page: { margin: 200 }\nbody: x',
    "theme: { locale: '!!' }\nbody: x",
    "body: '![](logo.png)'",
    "footer: '{page | int}'\nbody: x",
    'footer:\n  - if: page\n    text: x',
    'body:\n  - fields: { Name: name | money }',
    'body:\n  - fields: { Day: name | date }',
    'body:\n  - if: name > 1\n    text: x',
    "body: '{customer}'",
    'body:\n  - if: total > 100\n    fields: { D: name | date }',
    'body:\n  - table: customer',
    "body: '{customer.nam}'",
    "body: '{password}'",
    'body:\n  - feilds: { Name: name }',
    'body:\n  - feilds: { Name: name }\nmore: x\npage: { size: A4, tall: true }',
    'body:\n  - if: true\n    text: x',
    'body: 5',
    'title: [a]\nbody: x',
    'page: { landscape: maybe }\nbody: x',
    'page: { margin: much }',
    'body:\n  - table: 5',
    'theme: { color: 7 }',
    'body: &text x\ntitle: *text',
]

# A file as a whole, apart from its entries.
FILES = {
    'no documents at all': '{}\n',
    'an empty file': '',
    'a list for a file': '- a\n',
    'the default document': 'documents:\n  /things: {}\n',
    'the default document of an empty entry': 'documents:\n  /things:\n',
    'a resource that the contract lacks': 'documents:\n  /others: {}\n  /things: {}\n',
    'two resources with a mistake each': "documents:\n  /others: {}\n  /things: { body: '{nam}' }\n",
    'an entry that is a text': 'documents:\n  /things: page\n',
    'a path without a slash': 'documents:\n  things: {}\n',
    'an unknown key beside the documents': 'documents:\n  /things: {}\nmore: 1\n',
}

# A property beside the id, the other schemas and the definition that reads it.
OPEN_LINE = {'type': 'object'}
MAP_LINE = {'type': 'object', 'additionalProperties': TEXT}
LINE_REFERENCE = {'$ref': '#/components/schemas/Line'}
COLUMNS = 'body:\n  - table: rest\n    columns: { Text: text }'
CODED = {'allOf': [LINE_REFERENCE], 'properties': {'code': TEXT}}
SCHEMAS = [
    ('a row that names no member', {'type': 'array', 'items': OPEN_LINE}, COLUMNS),
    ('a row of any names', {'type': 'array', 'items': MAP_LINE}, COLUMNS),
    ('a list that may be null', {'type': ['array', 'null'], 'items': LINE_REFERENCE}, COLUMNS),
    ('the default of a list that may be null', {'type': ['array', 'null'], 'items': LINE_REFERENCE}, 'title: Default'),
    ('a schema of parts', CODED, "body: '{rest.code} {rest.text}'"),
    ('the default of a schema of parts', CODED, 'title: Default'),
    ('a reference to a reference', {'$ref': '#/components/schemas/Alias'}, "body: '{rest.text}'"),
    ('a mistake below a reference', {'$ref': '#/components/schemas/Alias'}, "body: '{rest.txt}'"),
    ('a schema that names itself', {'$ref': '#/components/schemas/Knot'}, "body: '{rest.next.next.text}'"),
    ('a mistake in a schema that names itself', {'$ref': '#/components/schemas/Knot'}, "body: '{rest.next.txt}'"),
    ('a choice of forms', {'oneOf': [TEXT, LINE_REFERENCE]}, "body: '{rest.text}'"),
    ('a list of values', {'type': 'string', 'enum': ['open', 'done']}, 'body:\n  - if: rest == "open"\n    text: Open'),
    ('an expression that cannot be read', TEXT, 'body:\n  - if: rest = "open"\n    text: Open'),
    ('a constant number', {'type': 'integer', 'const': 7}, "body: '{rest | int}'"),
    ('a least number', {'type': 'integer', 'minimum': 40}, "body: '{rest | int}'"),
    ('a truth value', {'type': 'boolean'}, 'body:\n  - if: rest\n    text: "Yes"'),
    ('a word that YAML takes for a truth value', {'type': 'boolean'}, 'body:\n  - if: rest\n    text: Yes'),
    ('a moment', {'type': 'string', 'format': 'date-time'}, "body: '{rest | date}'"),
    ('rows of rows', {'type': 'array', 'items': {'type': 'array', 'items': TEXT}}, "body:\n  - each: rest\n    body:\n      - each: value\n        text: '{value}'"),
    ('an object of no names', {'type': 'object'}, "body: '{rest.any}'"),
    ('a value of no type', {}, "body: '{rest}'"),
]
SCHEMA_ITEMS = {
    'a schema of parts': {'rest': {'code': 'C'}},
    'a reference to a reference': {'rest': {'text': 'T'}},
    'a schema that names itself': {'rest': {'next': {'next': {'text': 'deep'}}}},
    'a list of values': {'rest': 'open'},
    'a constant number': {'rest': 7},
    'a truth value': {'rest': True},
    'rows of rows': {'rest': [['a', 'b'], []]},
    'a row that names no member': {'rest': [{'text': 'a'}]},
}


def schema_case(name, rest, definition):
    knot = {'type': 'object', 'properties': {'text': TEXT, 'next': {'$ref': '#/components/schemas/Knot'}}}
    thing = {'type': 'object', 'required': ['id'], 'properties': {'id': {'type': 'string', 'readOnly': True}, 'rest': rest}}
    schemas = {'Line': LINE, 'Alias': LINE_REFERENCE, 'Knot': knot, 'Thing': thing}
    items = [{'id': '1'}, *([{'id': '2', **SCHEMA_ITEMS[name]}] if name in SCHEMA_ITEMS else [])]
    return case(name, entry(definition), schemas, items)


def cases():
    yield from (case(name, file) for name, file in FILES.items())
    yield from (case('definition: ' + definition.replace('\n', ' / '), entry(definition)) for definition in DEFINITIONS)
    yield from (schema_case(*one) for one in SCHEMAS)
    yield case('a page of HTML', entry("body: '{name}'"), types=['Text/HTML; charset=utf-8'])
    yield case('files of Word and Excel', entry("body: '{name}'"), types=[
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'])
    yield case('forms that no build writes', entry("body: '{nam}'"), types=['text/csv', 'text/html', 'application/pdf'])


if __name__ == '__main__':
    with open('declared-cases.json', 'w', encoding='utf-8', newline='\n') as file:
        lines = ',\n'.join(json.dumps(one, ensure_ascii=False) for one in cases())
        file.write(f'[\n{lines}\n]\n')
