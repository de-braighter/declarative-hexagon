"""Writes the shared cases of items that are asked for as documents.

Run from conformance/http with python3 -I document_cases.py; then let the Java build write the answers
(HttpCasesTest with -Dconformance.write=true). The cases replace the earlier documents-* entries of cases.json.
"""
import json

CASES = 'cases.json'
WEAVE = 'conformance/http/fixtures/documents/weave.yaml'
HTML = 'text/html'
WORD = 'application/vnd.openxmlformats-officedocument.wordprocessingml.document'
EXCEL = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
BROWSER = 'text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8'


def create(path, item):
    return {'method': 'POST', 'path': path, 'headers': {'Content-Type': 'application/json'},
            'body': json.dumps(item, ensure_ascii=False)}


def read(path, accept=None, method='GET'):
    request = {'method': method, 'path': path}
    if accept is not None:
        request['headers'] = {'Accept': accept}
    return request


FULL = {'number': '2026-007', 'customer': {'name': 'Ada Lovelace', 'city': 'Chur'}, 'day': '2026-12-27', 'paid': False,
        'lines': [{'text': 'Work', 'amount': 1234.565}, {'text': 'Travel | *late*', 'amount': 40}],
        'total': 1274.57, 'note': 'Thank you.\n\nUntil **soon**'}
HOSTILE = {'number': '<script>alert(1)</script>', 'customer': {'name': '"><img src=x onerror=alert(1)>'},
           'total': 0, 'note': '{number} & </style> ![](https://example.org/x.png)'}
LEAST = {'number': '1', 'customer': {'name': 'Zoë 🌍'}, 'total': 9007199254740993}


def page_cases():
    """An item as its page: with everything, with only what the contract requires, and with text that tries to be markup."""
    return {'name': 'documents-pages', 'weave': WEAVE, 'requests': [
        create('/invoices', FULL),
        read('/invoices/{1}'),
        read('/invoices/{1}', HTML),
        read('/invoices', HTML),
        create('/invoices', HOSTILE),
        read('/invoices/{2}', HTML),
        create('/invoices', LEAST),
        read('/invoices/{3}', HTML),
        create('/customers', {'name': 'Ada', 'e-mail': 'ada@example.org', 'tags': ['new', 'late']}),
        read('/customers/{4}', HTML),
        create('/notes', {'text': 'x'}),
        read('/notes/{5}', HTML),
        read('/invoices/none', HTML),
        read('/invoices/{1}', HTML, 'PUT'),
    ]}


def office_cases():
    """An item as a file of Word and of Excel, named by its title."""
    return {'name': 'documents-office', 'weave': WEAVE, 'requests': [
        create('/invoices', FULL),
        read('/invoices/{1}', WORD),
        read('/invoices/{1}', EXCEL),
        read('/invoices/{1}', f'{WORD};q=0.5, {EXCEL};q=0.6, */*;q=0.1'),
        create('/invoices', HOSTILE),
        read('/invoices/{2}', WORD),
        read('/invoices/{2}', EXCEL),
        create('/customers', {'name': 'Ada'}),
        read('/customers/{3}', WORD),
        read('/invoices/none', WORD),
    ]}


ACCEPTS = [
    '*/*', BROWSER, 'application/json', 'TEXT/HTML', 'text/*', 'text/html, application/json', 'application/json, text/html',
    'text/html;q=0.5, application/json;q=0.4', 'text/html;q=0.4, application/json;q=0.5', 'text/html;q=0.5, */*;q=0.1',
    'text/html;q=0, */*', 'text/html;q=0', 'text/html;q=0.001', 'text/html ; q=0.7 , application/json ; Q=0.6',
    'text/html;charset=utf-8;q=0.9, application/json;q=0.8', 'text/html;q=2', 'text/html;q=1.0000', 'text/html;q=',
    'image/png', 'application/pdf, */*;q=0.1', 'text', '*/html', ',,text/html,', '',
    'text/html;q=0.2, text/*;q=0.9, application/json;q=0.5', 'text/html;q=0.5;q=0.1, application/json;q=0.3',
]


def accept_cases():
    """What the header Accept chooses."""
    return {'name': 'documents-accept', 'weave': WEAVE, 'requests': [
        create('/customers', {'name': 'Ada'}),
        *[read('/customers/{1}', accept) for accept in ACCEPTS],
    ]}


with open(CASES, encoding='utf-8') as file:
    content = json.load(file)
kept = [case for case in content['cases'] if not case['name'].startswith('documents-')]
content['cases'] = [*kept, page_cases(), office_cases(), accept_cases()]
with open(CASES, 'w', encoding='utf-8') as file:
    json.dump(content, file, indent=2, ensure_ascii=False)
    file.write('\n')
