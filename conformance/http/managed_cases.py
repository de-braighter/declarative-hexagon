"""Writes the shared cases of rules that read the stored item, give values of an item, or stand before an action.

Run from conformance/http with python3 -I managed_cases.py; then let the Java build write the answers
(HttpCasesTest with -Dconformance.write=true). The cases replace the earlier managed-* entries of cases.json.
"""
import json

CASES = 'cases.json'
MANAGED = 'conformance/http/fixtures/managed/weave.yaml'
RENEWAL = 'example/renewal/weave.yaml'


def send(method, path, body=None, match=None, words=True):
    """A request whose body goes as written, so a number keeps every sign."""
    request = {'method': method, 'path': path}
    headers = {}
    if body is not None:
        headers['Content-Type'] = 'application/json'
    if match is not None:
        headers['If-Match'] = match
    if headers:
        request['headers'] = headers
    if body is not None:
        request['body'] = body
    if not words:
        request['words'] = False
    return request


def order(lines, more=''):
    return '{"customer":"Post","lines":[' + ','.join(lines) + ']' + more + '}'


def line(quantity, price):
    return '{"quantity":%s,"price":%s}' % (quantity, price)


TENS = [line(3, '0.1'), line(1, '0.2'), line(7, '19.95')]
NEEDS = '{"reason":"The supplier cannot promise it"}'


def order_cases():
    """The first reason counts: the form, the version, the state, and the rule last."""
    first = '/orders/{1}'
    return {'name': 'managed-orders', 'weave': MANAGED, 'requests': [
        send('POST', '/orders', order(TENS)),
        send('GET', first),
        send('PUT', first, order([line(10, '0.1')]), '*'),
        send('PUT', first, order([line(10, '0.1')]), '"old"'),
        send('PUT', first, order([line(10, '0.1')])),
        send('PUT', '/orders/none', order([]), '*'),
        send('PUT', first, order([line(4, '250')]), '*'),
        send('POST', first + '/reject', '{"reason":"no"}', '*', words=False),
        send('POST', first + '/reject', '{"reason":"Too much"}'),
        send('POST', first + '/reject', '{"reason":"Too much"}', '"old"'),
        send('POST', '/orders/none/reject', '{"reason":"Too much"}', '*'),
        send('POST', first + '/reject', '{"reason":"Too much"}', '*'),
        send('POST', first + '/pause', None, '*'),
        send('GET', first),
        send('POST', first + '/reject', NEEDS, '*'),
        send('POST', first + '/reject', '{"reason":"Too much"}', '*'),
        send('PUT', first, order([]), '*'),
        send('GET', first),
        send('POST', '/orders', order([line(1, '999.99')])),
        send('POST', '/orders/{2}/pause', None, '*'),
        send('POST', '/orders/{2}/reject', '{"reason":"Too much"}', '*'),
        send('DELETE', '/orders/{2}', None, '*'),
        send('POST', '/orders', order([line(1, '-1')])),
        send('GET', '/orders'),
    ]}


def number_cases():
    """The total keeps every digit, and what a caller sends for it never counts, whatever it is."""
    requests = [send('POST', '/orders', order(lines, more)) for lines, more in [
        ([], ''),
        ([line(1, '1e2')], ''),
        ([line(2, '0.50')], ''),
        ([line(1, '0.123456789012345678901234567890')], ''),
        ([line('9007199254740993', '1')], ''),
        ([line('9223372036854775807', '3.7')], ''),
        ([line(1, '1e-30')], ''),
        ([line(1, '1')], ',"total":999'),
        ([line(1, '1')], ',"total":"nine"'),
        ([line(1, '1')], ',"total":null'),
        ([line(1, '1')], ',"status":"rejected"'),
        ([line(1, '1')], ',"id":"mine"'),
    ]]
    reads = [send('GET', '/orders/{%d}' % number) for number in range(1, 13)]
    changes = [send('PUT', '/orders/{1}', order([line(3, '0.1')], ',"total":{"a":1}'), '*')]
    return {'name': 'managed-numbers', 'weave': MANAGED, 'requests': requests + reads + changes}


def note_cases():
    """Each rule gives its own values: one on the creation, two on a change. What no rule gives keeps its value."""
    def note(title, amount, more=''):
        return '{"title":"%s","amount":%s%s}' % (title, amount, more)
    first = '/notes/{1}'
    return {'name': 'managed-notes', 'weave': MANAGED, 'requests': [
        send('POST', '/notes', note('First', 5, ',"said":"forged","long":true,"double":1')),
        send('GET', first),
        send('PUT', first, note('Second', 50, ',"double":1,"said":"forged"')),
        send('GET', first),
        send('PUT', '/notes/none', note('Second', 50)),
        send('POST', first + '/close'),
        send('POST', first + '/close'),
        send('POST', '/notes/none/close'),
        send('PUT', first, note('Third', 7)),
        send('GET', first),
        send('POST', '/notes', note('Large', '4503599627370497')),
        send('PUT', '/notes/{2}', note('Large', 1)),
        send('POST', '/notes', note('Larger', '4611686018427387903')),
        send('GET', '/notes/{3}'),
    ]}


def renewal_cases():
    """A composition of rules reads the stored cap, and its verdict decides about the change."""
    def contract(months, **more):
        values = {'title': 'A', 'months': months, 'score': 80, 'overdueDays': 0, 'years': 6, 'listCents': 100000,
            'costCents': 50000, 'signed': True}
        values.update(more)
        return json.dumps(values)
    first = '/contracts/{1}'
    return {'name': 'managed-renewal', 'weave': RENEWAL, 'requests': [
        send('POST', '/contracts', contract(61)),
        send('POST', '/contracts', contract(24, agreedNetCents=1, decision='Review')),
        send('PUT', first, contract(24)),
        send('PUT', first, contract(24, listCents=200000)),
        send('PUT', first, contract(24, signed=False)),
        send('PUT', first, contract(24, listCents=90000)),
        send('PUT', first, contract(24)),
        send('PUT', first, contract(24, score=101), words=False),
        send('PUT', '/contracts/none', contract(24)),
        send('GET', first),
    ]}


def main():
    with open(CASES, encoding='utf-8') as file:
        cases = json.load(file)
    kept = [case for case in cases['cases'] if not case['name'].startswith('managed-')]
    cases['cases'] = kept + [order_cases(), number_cases(), note_cases(), renewal_cases()]
    with open(CASES, 'w', encoding='utf-8') as file:
        json.dump(cases, file, indent=2, ensure_ascii=False)
        file.write('\n')


main()
