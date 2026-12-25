"""Writes the shared cases of the door of agents: requests of JSON-RPC to /mcp that try what a reader of JSON, of
headers and of versions can read apart. Each case starts the application with the door, as --mcp does.

Run from conformance/http with python3 -I mcp_cases.py; then let the Java build write the answers
(HttpCasesTest with -Dconformance.write=true). The cases replace the earlier mcp-* entries of cases.json.
"""
import base64
import json

CASES = 'cases.json'
TASKS = 'example/tasks/weave.yaml'
EXPENSES = 'example/expenses/weave.yaml'
NOTES = 'conformance/http/fixtures/notes/weave.yaml'
PERSONS = 'conformance/suites/mcp/persons.yaml'
MODERN = '2026-07-28'
META = 'io.modelcontextprotocol/'
LEGACY = '2025-06-18'


def meta():
    return {META + 'protocolVersion': MODERN, META + 'clientCapabilities': {}}


def message(method, params=None, id_=1):
    parameters = dict(params or {})
    parameters['_meta'] = meta()
    return {'jsonrpc': '2.0', 'id': id_, 'method': method, 'params': parameters}


def headers_of(method, name=None, more=None):
    headers = {'Content-Type': 'application/json', 'MCP-Protocol-Version': MODERN, 'Mcp-Method': method}
    if name is not None:
        headers['Mcp-Name'] = name
    headers.update(more or {})
    return headers


def post(body, headers, hex_=False):
    request = {'method': 'POST', 'path': '/mcp', 'headers': headers, 'body': body}
    if hex_:
        request['hex'] = True
    return request


def modern(method, params=None, name=None, more=None, id_=1):
    return post(json.dumps(message(method, params, id_), separators=(',', ':')), headers_of(method, name, more))


def call(tool, arguments_text, more=None):
    """A call whose arguments go as written, so a number keeps every sign."""
    body = json.dumps(message('tools/call', {'name': tool, 'arguments': 'HERE'}), separators=(',', ':'))
    return post(body.replace('"HERE"', arguments_text), headers_of('tools/call', tool, more))


def wordless(request):
    """A call whose problem holds the words of the validator, which each build has its own of."""
    request['words'] = False
    return request


def legacy(text, version=LEGACY):
    headers = {'Content-Type': 'application/json'}
    if version is not None:
        headers['MCP-Protocol-Version'] = version
    return post(text, headers)


def listed(text):
    return post(text, headers_of('tools/list'))


def nested(depth):
    return '[' * depth + ']' * depth


def json_cases():
    right = json.dumps(message('tools/list'), separators=(',', ':'))
    bodies = [
        right.replace('"jsonrpc":"2.0"', '"jsonrpc":2.0'),
        right.replace('"jsonrpc":"2.0"', '"jsonrpc":"2.00"'),
        right.replace('"jsonrpc":"2.0"', '"jsonrpc":"2.0","jsonrpc":"2.0"'),
        right.replace('"id":1', '"id":1.0'),
        right.replace('"id":1', '"id":1e2'),
        right.replace('"id":1', '"id":-0'),
        right.replace('"id":1', '"id":9223372036854775808'),
        right.replace('"id":1', '"id":true'),
        right.replace('"id":1', '"id":null'),
        right.replace('"id":1', '"id":{}'),
        right.replace('"id":1', '"id":"\\u0000"'),
        right.replace('"id":1', '"id":1e9999999999'),
        right.replace('"method":"tools/list"', '"method":1'),
        right + ' ',
        right + ' x',
        right + right,
        '\ufeff' + right,
        ' \t\r\n' + right,
        '\u00a0' + right,
        '[]', '{}', 'null', '1', '"x"', '',
        right.replace('"_meta"', '"x":' + nested(1000) + ',"_meta"'),
        right.replace('"_meta"', '"x":' + nested(1001) + ',"_meta"'),
        right.replace('"params":{', '"params":[{').replace('}}}', '}}]}'),
    ]
    requests = [listed(body) for body in bodies]
    utf16 = ('\ufeff' + right).encode('utf-16-be').hex()
    requests.append(post(utf16, headers_of('tools/list'), hex_=True))
    requests.append(post(right.encode('utf-8').hex().replace('22', 'c0a2', 1), headers_of('tools/list'), hex_=True))
    requests.append(post(right.replace('tools/list', 'tools/list\\ud800').encode('utf-8').hex(), headers_of('tools/list'), hex_=True))
    # Jackson reads a name of at most 50,000 signs.
    for length in [50_000, 50_001]:
        requests.append(post(json.dumps(message('tools/list', {'a' * length: 1}), separators=(',', ':')), headers_of('tools/list')))
    return {'name': 'mcp-json', 'weave': TASKS, 'mcp': True, 'requests': requests}


def header_cases():
    list_ = 'tools/list'
    tool = 'tasks_list'
    encoded = base64.b64encode(tool.encode()).decode()
    names = ['=?base64?' + encoded + '?=', '=?BASE64?' + encoded + '?=', '=?base64?' + encoded.rstrip('=') + '?=',
        '=?base64? ' + encoded + '?=', '=?base64?' + encoded + '?= ', '=?base64?' + base64.b64encode(b'tasks_\xff').decode() + '?=',
        '=?base64??=', '=?base64?', 'TASKS_LIST', ' tasks_list', 'tasks_list ']
    requests = [modern('tools/call', {'name': tool, 'arguments': {}}, name=name) for name in names]
    # Java's new String keeps a leading BOM, and reads an encoded surrogate as one U+FFFD.
    bom = '=?base64?' + base64.b64encode('\ufeff'.encode() + tool.encode()).decode() + '?='
    requests.append(modern('tools/call', {'name': tool, 'arguments': {}}, name=bom))
    surrogate = '=?base64?' + base64.b64encode(b'tasks_\xed\xa0\x80').decode() + '?='
    requests.append(modern('tools/call', {'name': 'tasks_\ufffd', 'arguments': {}}, name=surrogate))
    requests.append(modern('tools/call', {'name': 'tasks_\ufffd\ufffd\ufffd', 'arguments': {}}, name=surrogate))
    for header in [{'MCP-Protocol-Version': MODERN.upper() + ' '}, {'Mcp-Method': 'TOOLS/LIST'}, {'Mcp-Method': ' tools/list'},
            {'Content-Type': 'application/json; charset=utf-8'}, {'Content-Type': 'APPLICATION/JSON'},
            {'Content-Type': 'application/json-rpc'}, {'Content-Type': 'application/jsonx'}, {'Accept': 'text/event-stream'}]:
        requests.append(modern(list_, more=header))
    requests.append(post(json.dumps(message(list_)), {'MCP-Protocol-Version': MODERN, 'Mcp-Method': list_}))
    return {'name': 'mcp-headers', 'weave': TASKS, 'mcp': True, 'requests': requests}


def version_cases():
    requests = []
    for asked in [LEGACY, '2025-11-25', '2024-11-05', '2099-01-01', 2025, None]:
        params = {'capabilities': {}, 'clientInfo': {'name': 'test', 'version': '1'}}
        if asked is not None:
            params['protocolVersion'] = asked
        requests.append(legacy(json.dumps({'jsonrpc': '2.0', 'id': 'a', 'method': 'initialize', 'params': params}), None))
    for version in [LEGACY, '2025-11-25', None, MODERN, '1900-01-01']:
        requests.append(legacy('{"jsonrpc":"2.0","id":2,"method":"ping"}', version))
        requests.append(legacy('{"jsonrpc":"2.0","id":3,"method":"server/discover"}', version))
        requests.append(legacy('{"jsonrpc":"2.0","id":4,"method":"resources/list"}', version))
        requests.append(legacy('{"jsonrpc":"2.0","method":"notifications/initialized"}', version))
    right = message('tools/list')
    for spoil in [{META + 'protocolVersion': LEGACY}, {META + 'protocolVersion': 2026}, {META + 'clientCapabilities': []},
            {META + 'clientCapabilities': None}]:
        spoiled = json.loads(json.dumps(right))
        spoiled['params']['_meta'].update(spoil)
        requests.append(listed(json.dumps(spoiled)))
    requests.append(modern('initialize', {'protocolVersion': MODERN}))
    requests.append(modern('ping'))
    requests.append(modern('server/discover'))
    requests.append(modern('tools/list', {'cursor': None}))
    requests.append(modern('tools/list', {'cursor': ''}))
    requests.append(modern('tools/list', {'cursor': 1}))
    return {'name': 'mcp-versions', 'weave': TASKS, 'mcp': True, 'requests': requests}


def argument_cases():
    """No call creates an item: its id, which the build chooses, would stand in the answer."""
    requests = [
        call('tasks_list', 'null'),
        call('tasks_list', '[]'),
        call('tasks_list', '"x"'),
        call('tasks_list', '{"other":1}'),
        wordless(call('tasks_create', '{"values":{"2":1,"1":1,"b":1,"a":1}}')),
        wordless(call('tasks_create', '{"values":{"title":""}}')),
        call('tasks_create', '{"values":{"title":"Three"},"id":"x"}'),
        call('tasks_create', '{"values":{"title":"Four"},"version":"1"}'),
        call('tasks_create', '{"title":"Five"}'),
        call('tasks_create', '{"values":[]}'),
        call('tasks_create', '{"values":null}'),
        call('tasks_create', '{}'),
        call('tasks_read', '{"id":1}'),
        call('tasks_read', '{"id":"x","\U0001F600":1}'),
        call('tasks_read', '{"id":"x","\\ud800":1}'),
        call('tasks_read', '{"id":"\U0001F600"}'),
        call('tasks_read', '{"id":""}'),
        call('tasks_read', '{"id":null}'),
        call('tasks_read', '{"id":"nobody"}'),
        call('tasks_read', '{}'),
        call('tasks_update', '{"id":"nobody","values":{"title":"x"}}'),
        call('tasks_update', '{"id":"nobody","values":{"title":"x"},"version":"1"}'),
        call('tasks_finish', '{"id":"nobody","version":"1"}'),
        call('tasks_finish', '{"id":"nobody","version":1}'),
        call('tasks_burn', '{}'),
        modern('tools/call', {'arguments': {}}, name=None),
        modern('tools/call', {'name': 1, 'arguments': {}}, name='1'),
    ]
    return {'name': 'mcp-arguments', 'weave': TASKS, 'mcp': True, 'requests': requests}


def number_cases():
    numbers = ['1', '1.0', '1e0', '10e-1', '"1"', '-0', '-1', '50', '51', '50.0000000000000000001', '9223372036854775807',
        '9223372036854775808', '18446744073709551616', '1e19', '1e400', '1e9999999999', '1e-400', 'true', 'null', '[1]']
    requests = [wordless(call('notes_list', '{"limit":' + number + '}')) for number in numbers]
    requests += [call('notes_list', '{"offset":' + number + '}') for number in ['9223372036854775807', '9223372036854775808', '0e5']]
    return {'name': 'mcp-numbers', 'weave': NOTES, 'mcp': True, 'requests': requests}


def method_cases():
    requests = [{'method': method, 'path': '/mcp'} for method in ['GET', 'PUT', 'DELETE', 'OPTIONS', 'HEAD']]
    requests += [{'method': method, 'path': '/.well-known/oauth-protected-resource/mcp'} for method in ['GET', 'POST']]
    requests += [{'method': 'GET', 'path': '/mcp/'}, {'method': 'GET', 'path': '/MCP'}]
    requests.append(listed('"' + 'x' * (1 << 20) + '"'))
    requests.append(post(json.dumps(message('tools/list')), headers_of('tools/list', more={'Origin': 'https://other.example'})))
    requests.append(post(json.dumps(message('tools/list')), headers_of('tools/list', more={'Sec-Fetch-Site': 'same-site'})))
    requests.append(post(json.dumps(message('tools/list')), headers_of('tools/list', more={'Sec-Fetch-Site': 'none'})))
    return {'name': 'mcp-methods', 'weave': TASKS, 'mcp': True, 'requests': requests}


def person_cases():
    bearers = ['Bearer {key}.Sam', 'bearer {key}.Sam', 'BEARER  {key}.Sam', 'Bearer {key}.Sam ', 'Bearer  {key}.%53am',
        'Bearer {key}.S%61m', 'Bearer {key}.Sam%', 'Bearer {key}.', 'Bearer {key}', 'Bearer {key}.Nobody',
        'Bearer {key}.Sam.Lea', 'Bearer {key}x.Sam', 'Bearer x{key}.Sam', 'Basic {key}.Sam', 'Bearer\t{key}.Sam', '']
    requests = [modern('tools/list', more={'Authorization': bearer}) for bearer in bearers]
    requests.append(modern('tools/list', more={'Authorization': 'Bearer {key}.Sam', 'X-Forwarded-For': '10.0.0.1'}))
    requests.append(modern('tools/list', more={'Authorization': 'Bearer {key}.Sam', 'Forwarded': 'for=10.0.0.1'}))
    requests.append(call('expenses_create', '{"values":{"title":"T","amount":1}}', more={'Authorization': 'Bearer {key}.Fay'}))
    requests.append(call('expenses_create', '{"values":{"title":"T","amount":1}}'))
    requests.append(call('expenses_create', '{"values":{"title":"T","amount":1e-20000}}', more={'Authorization': 'Bearer {key}.Sam'}))
    requests.append(call('expenses_create', '{"values":{"title":"T","amount":0.0}}', more={'Authorization': 'Bearer {key}.Sam'}))
    requests.append(call('expenses_list', '{}', more={'Authorization': 'Bearer {key}.Sam'}))
    return {'name': 'mcp-persons', 'weave': EXPENSES, 'persons': PERSONS, 'mcp': True, 'requests': requests}


def refused_cases():
    return [
        {'name': 'mcp-path-taken', 'weave': 'conformance/http/fixtures/mcp/taken/weave.yaml', 'mcp': True, 'refused': True},
        {'name': 'mcp-path-free-without-door', 'weave': 'conformance/http/fixtures/mcp/taken/weave.yaml',
            'requests': [{'method': 'GET', 'path': '/mcp'}]},
    ]


def write_fixtures():
    import os
    import re
    folder = 'fixtures/mcp/taken'
    os.makedirs(folder, exist_ok=True)
    for name in ['openapi.yaml', 'weave.yaml']:
        with open('../../example/tasks/' + name, encoding='utf-8') as source:
            text = source.read().replace('/tasks', '/mcp')
        with open(folder + '/' + name, 'w', encoding='utf-8') as target:
            target.write(re.sub(r'\$schema=\.\./\.\./', '$schema=../../../../../', text))


def long_name_cases():
    """Bodies of REST with names that Jackson does not read: longer than it takes, or with a lone surrogate."""
    names = ['b' * 50_000, 'b' * 50_001, '\\ud800', '\\udc00', 'a\\ud800b', '\\ud800\\ud800', '\\ud83d\\ude00']
    requests = [wordless({'method': 'POST', 'path': '/notes', 'headers': {'Content-Type': 'application/json'},
        'body': '{"title":"a","' + name + '":1}'}) for name in names]
    return {'name': 'mcp-names-of-rest', 'weave': NOTES, 'requests': requests}


def main():
    write_fixtures()
    with open(CASES, encoding='utf-8') as file:
        cases = json.load(file)
    kept = [case for case in cases['cases'] if not case['name'].startswith('mcp-')]
    made = [long_name_cases(), json_cases(), header_cases(), version_cases(), argument_cases(), number_cases(), method_cases(), person_cases()] + refused_cases()
    cases['cases'] = kept + made
    with open(CASES, 'w', encoding='utf-8') as file:
        json.dump(cases, file, indent=2, ensure_ascii=False)
        file.write('\n')


main()
