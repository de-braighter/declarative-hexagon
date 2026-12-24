"""Writes the shared cases of formats: one POST per probe, one case per format, and the contract that names them.

Run from conformance/http with python3 -I formats_cases.py; then let the Java build write the answers
(HttpCasesTest with -Dconformance.write=true). The probes come from the sources of networknt 1.5.9, ethlo ITU
1.14.0, java.net.URI and Apache's EmailValidator: each tries one branch of the Java code.
"""
import json

FORMATS = {
    'date': 'date', 'dateTime': 'date-time', 'time': 'time', 'duration': 'duration', 'email': 'email',
    'hostname': 'hostname', 'ipv4': 'ipv4', 'ipv6': 'ipv6', 'uri': 'uri', 'uriReference': 'uri-reference',
    'uriTemplate': 'uri-template', 'uuid': 'uuid', 'jsonPointer': 'json-pointer',
    'relativeJsonPointer': 'relative-json-pointer', 'alpha': 'alpha', 'alphanumeric': 'alphanumeric',
    'color': 'color', 'ipAddress': 'ip-address', 'phone': 'phone', 'style': 'style', 'utcMillisec': 'utc-millisec',
    'int32': 'int32', 'byte': 'byte',
}

L63 = 'b' * 63
PROBES = {
    'date': ['2024-02-29', '2023-02-29', '2024-13-01', '2024-00-10', '2024-1-01', '24-01-01', '2024-01-01T', '',
        '+02024-01-01', '+00000-01-01', '+002024-02-29', '+0002023-02-29', '+0000002024-12-31', '+0000009999-12-31',
        '+0000010000-01-01', '+12024-01-01', '+00000002024-01-01', '+2024-01-01', '-2024-01-01', '-0000-01-01',
        '-02024-01-01', '02024-01-01', '\uff12\uff10\uff12\uff14-01-01'],
    'dateTime': [
        '2024-02-29T10:00:00Z', '2024-02-30T10:00:00Z', '2023-02-29T10:00:00Z', '2024-02-29T10:00:00',
        '2024-02-29t10:00:00z', '2024-02-29 10:00:00Z', '2024-12-31T23:59:60Z', '2024-12-31T22:59:60-01:00',
        '2024-06-30T12:00:60Z', '2024-02-29T10:00:00.123456789+05:30', '2024-02-29T24:00:00Z',
        '2024-02-29T10:00:00+24:00', '0000-01-01T00:00:00Z', '2024-2-29T10:00:00Z', '',
        '2024-02-29T10:00:00Zxyz', '2024-02-29T10:00:00Zz', '2024-02-29T10:00:00+05x30', '2024-02-29T10:00:00+0530',
        '2024-02-29T10:00:00+05:30x', '2024-02-29T10:00:00.Z', '2024-02-29T10:00:00.1234567890Z',
        '2024-02-29T10:00:00.5', '2024-02-29T10:00:00.5Zx', '2024-02-29T10:00:00+18:00', '2024-02-29T10:00:00+18:01',
        '2024-02-29T10:00:00+19:00', '2024-02-29T10:00:00-00:00', '2024-02-29T10:00:00+00:00',
        '2024-02-29T10:00:00-00:30', '2024-02-29T10:00:00+05:60', '2024-02-29T10:60:00Z', '2024-02-29T10:00Z',
        '2024-02-29T10:00', '2024-02-29T10:00:0Z', '2024-02-29X10:00:00Z', '2024-13-01T10:00:00Z',
        '2016-12-31T23:59:60Z', '2016-12-31T23:59:60', '2016-12-31T23:59:60.5', '2016-12-31T23:59:60+00:00',
        '2016-12-31T23:59:60+01:00', '2016-12-31T22:59:60-01:00', '2017-01-01T00:59:60+01:00',
        '2017-12-31T23:59:60Z', '1979-12-31T23:59:60Z', '1989-12-31T23:59:60Z', '2015-06-30T23:59:60Z',
        '2016-06-30T23:59:60Z', '2015-06-30T23:59:61Z', '2015-06-30T23:58:60Z', '2015-06-30T23:59:60.999999999Z',
        '+2024-02-29T10:00:00Z', '2024-02-29T10:00:00\u00a0Z', '\u0662024-02-29T10:00:00Z',
    ],
    'time': [
        '10:00:00Z', '10:00:00', '23:59:60Z', '10:00:00+01:00', '10:00', '25:00:00Z', '10:00:00.5Z', '10:00:00z',
        '10:00:00Zjunk', '10:00:00+01:00junk', '10:00:00zjunk', '10:00:00.Z', '10:00:00.1234567891Z',
        '10:00:00.123456789Z', '10:00:00+24:00', '10:00:00+23:59', '10:00:00+1:00', '10:00:00+0100',
        '23:59:60+00:00', '00:59:60+01:00', '23:59:60-00:01', '22:59:60-01:00', '23:59:61Z', '24:00:00Z',
        '10:60:00Z', '10:00:60Z', '10:00Z', '10:00:00 Z', '1:00:00Z', '10:00:00+60:00', '99:59:60Z', '',
    ],
    'duration': [
        'P1D', 'PT1H', 'P1W', 'P1Y2M3DT4H5M6S', 'P', 'PT', 'P1.5D', 'PT0.5S', 'P1W1D', '-P1D', 'P1H',
        'p1d', 'pt1h', 'p', 'pt', 'P1DT', 'P0D', 'P1M1W', 'PT1H1S', 'P1Y', 'p1w', 'P1DT1M', 'PT', '',
    ],
    'email': [
        'a@b.c', 'a@b', 'a', '"a b"@c.d', 'a@[127.0.0.1]', 'a..b@c.d', '.a@b.c', 'a@b..c', 'ä@b.c', 'a@ä.c',
        'a+b@c.d', 'a@-b.c', 'a@localhost', 'a@localdomain', 'a@b.com', 'a@b.co.uk', 'a@B.COM', 'a@b.arpa',
        'a@b.xn--p1ai', 'a@пример.рф', 'a@ПРИМЕР.РФ', 'a@bücher.de', 'a@BÜCHER.de', 'a@straße.de',
        'a@b.c.d.com', 'a@[IPv6:::1]', 'a@[::1]', 'a@[1.2.3.4]', 'a@[300.1.1.1]', 'a@[IPv6:1:2:3:4:5:6:7:8]',
        'a@[::+1]', 'a@[1::2/64]', 'a@[fe80::1%eth0]', 'a@[1:2:3:4:5:6:7:8:9]', 'a@[::ffff:1.2.3.4]',
        '"a b"@b.com', 'a\\ b@b.com', 'a.b@c.com', 'a.@c.com', "a'b@c.com", 'ä@b.com', 'a' * 64 + '@b.com',
        'a' * 65 + '@b.com', 'a@-b.com', 'a@b-.com', 'a@b_c.com', 'a@com', 'a@.com', 'a@b.com.', 'a@xn--bcher-kva.de',
        'a@b.unknowntld', 'a@b..com', 'a@b c.com', 'a@@b.com', 'a@b@c.com', '"a@b"@c.com', 'a@' + L63 + '.com',
        'a@' + 'b' * 64 + '.com', 'a@1.2.3.4', 'a@123.com', 'a@b.123', 'a@b.c0m', 'a@b.com\n', '"a\\"b"@c.com',
        '"a"b@c.com', 'a@[IPv6:fe80::1]', 'a@[ipv6:::1]', 'a@[]', 'a@[a]', '(a)@b.com', 'a@b.com.c',
        'a@xn--4ca.com', 'a@ä', 'a@ä.ä', 'a@b.\u0440\u0444', '\u00a0@b.com', 'a\u0085b@c.com', '',
    ],
    'hostname': [
        'example.com', 'a', '-a.com', 'a-.com', 'a_b.com', 'ä.com', 'xn--bcher-kva.example', 'a.' + L63 + '.com',
        'a.' + 'b' * 64 + '.com', 'example.com.', '1.2.3.4', '.com', 'a..b', 'A.COM', 'a-b.c-d', '', '0', '-',
    ],
    'ipv4': ['127.0.0.1', '256.0.0.1', '01.2.3.4', '1.2.3', '1.2.3.4.5', ' 1.2.3.4', '0.0.0.0', '1.2.3.04',
             '255.255.255.255', '1.2.3.4 ', '1.2.3.4\n', '\u0661.2.3.4', ''],
    'ipv6': ['::1', '::', '1::2::3', 'fe80::1%eth0', '::ffff:1.2.3.4', '1:2:3:4:5:6:7:8', '1:2:3:4:5:6:7:8:9',
             '12345::1', '::1/64', 'FE80::1', '1:2:3:4:5:6:7::', '::ffff:1.2.3.256', '1::', ' ::1', '::1 ',
             '1:2:3:4:5:6:1.2.3.4', '1:2:3:4:5:6:7:1.2.3.4', ':1::2', '1::2:', 'g::1', '::0001', '::00001', ''],
    'uri': [
        'https://example.com/a?b#c', 'urn:isbn:123', 'a', '//example.com', 'http://ä.com', 'http://a b.com',
        'mailto:a@b.c', 'http://[::1]/', 'http://example.com/%zz', 'x:', 'http://', 'http:', 'a:', ':',
        'http://[::1]:8080/', 'http://[v1.x]/', 'http://[::1%25eth0]/', 'http://[::1%eth0]/', 'http://[::1%]/',
        'http://user@host:80/p?q#f', 'http://h/p?a[1]=2', 'http://h/p?a%5B1%5D=2', 'file:///a', 'mailto:', 'urn:',
        'http://h:99999999999/', 'http://h:/', 'http://-h/', 'http://h-/', 'http://1.2.3.4/', 'http://1.2.3.400/',
        'http://1.2.3/', 'http://a.1b/', 'http://%41/', 'http://%zz/', 'http://h/a b', 'http://h/\u00e4',
        '1h://a', 'a+b-c.d:x', 'a,b:x', 'http://h#f#g', 'http://h?q#', 'http:/', 'tel:+1', 'http://h/p;x', 'x:/a',
        'http://[::1', 'http://h]/', 'http://a@b@c/', 'http://h:8a/', 'http://h:80:90/', 'http://[1::2::3]/',
        'http://[::1.2.3.4]/', 'http://[1:2:3:4:5:6:7:8]/', 'http://[1:2:3:4:5:6:7:8:9]/', 'http://_h/',
        'http://h_/', 'http://h.1/', 'http://1.h/', 'http://h..com/', 'http://h./', 'http://.h/', 'http:#f',
        'http:?q', 'h:/?a[', 'h:x?a[', 'http://h/\u007f', 'http://h/\u0080', 'http://h/\u0081', '\u00e4:x',
        'http://h/%E4', 'a:%', 'a:%4', 'http://h\\x/', 'http://[::1]x/', 'http://user:pw@[::1]:1/', '',
    ],
    'uriReference': [
        '/a/b', 'a', '#x', '', 'http://a/b', '%zz', 'a b', '\\\\a', '//h/p', '../a', '?q', '#f', '%41', '%4',
        'a:b', ':a', 'http://[::1]/?[', '\u007f', 'ä', '//', '///', '//h', '//h:x', 'a?[', 'a#[', '[', 'a[b',
        '//[::1]', '//user@', '//:80', '//@h', '#', '?', '%', 'a%2', 'http:', 'http://',
    ],
    'uriTemplate': ['/a/{b}', '/a/{b', '/a/{+b}', '/a/{b*}', '/a/}', 'http://a/{b,c}', '/a/{b:3}', '/a/{b:0}',
                    '/a/{b.c}', '/a/{b..c}', '/a/{%41}', '/a/%4', '/a/ä', '/a/ b', '/a/"', '{}', '{=a}', ''],
    'uuid': ['123e4567-e89b-12d3-a456-426614174000', '123E4567-E89B-12D3-A456-426614174000',
             '123e4567e89b12d3a456426614174000', 'urn:uuid:123e4567-e89b-12d3-a456-426614174000',
             '123e4567-e89b-12d3-a456-42661417400', '{123e4567-e89b-12d3-a456-426614174000}',
             '00000000-0000-0000-0000-000000000000', 'g23e4567-e89b-12d3-a456-426614174000'],
    'jsonPointer': ['', '/a', '/a~0b', '/a~2', 'a', '/~1', '#/a', '/', '//', '/a/~', '/ä', '/a\nb'],
    'relativeJsonPointer': ['0', '1/a', '0#', '-1', '01', '1#/a', 'a', '10', '0/', '0/~2', ''],
    'alpha': ['abc', 'ABC', 'a1', '', 'ä', 'a b'],
    'alphanumeric': ['abc1', 'a_b', '', '1', 'ä1'],
    'color': ['#fff', '#ffffff', 'fff', '#ff', '#fffffff', 'red', 'Red', 'rgb(1,2,3)', 'rgb( 1 , 2 , 3 )',
              'rgb(256,2,3)', 'rgb(10%,20%,30%)', 'rgb(100%,0%,0%)', 'rgb(101%,0%,0%)', '#ggg', 'redd', ''],
    'ipAddress': ['1.2.3.4', '01.2.3.4', '001.2.3.4', '256.1.1.1', '1.2.3', ''],
    'phone': ['+41 79 123 45 67', '+1234567', '+123456', '0791234567', '+12345678901234567', '+1 2', ''],
    'style': ['color: red;', 'color:red', 'a', 'a:', ':b', 'a: b; c: d', ' a : b ', 'a\u0085: b'],
    'utcMillisec': ['123', '1.5', '1.', '.5', '', '-1', '1e3'],
    'int32': ['1', 'x'],
    'byte': ['YQ==', '!!'],
}

# Texts of some thousand signs, on which networknt's patterns overflowed Java's stack (from about 1,600 signs) or took
# time that grows with the square of a text; the scans of both builds answer them at once.
LONG = 5000
LONG_PROBES = {
    'style': ['a:' + ' ' * LONG + 'x', ':' * LONG + ';x', ' ' * LONG + 'x', 'a:' * LONG + ';;'],
    'utcMillisec': ['1' * LONG, '1' * LONG + 'x', '1' * LONG + '.' + '1' * LONG],
    'email': ['@' * LONG + ' ', 'a@' * LONG + ' x', 'a@' + 'b.' * LONG + 'de', 'a@' + '\u00e9.' * LONG + 'com',
              'a@\u00e9' + '\u0301' * LONG + '.com', 'a@b' + '\u00ad' * LONG + '.com'],
    'hostname': ['a.' * LONG + 'a', 'a.' * LONG, 'a' * LONG],
    'jsonPointer': ['/a' * LONG, '/' + 'a' * LONG, '/' * LONG + '~'],
    'relativeJsonPointer': ['0' + '/a' * LONG, '1' * LONG + '#', '0' + '/' * LONG + '#'],
    'uriTemplate': ['a' * LONG, '{' + 'a' * LONG + '}', '{' + 'a' * LONG, '%41' * LONG, '{' + 'a.' * LONG + 'a}'],
    'color': ['rgb(' + '1%' * LONG + ',1%,1%)', 'rgb(' + ' ' * LONG + '1,2,3)', 'rgb(' + '1%' * LONG + 'x'],
}

# Domains of an email beyond ASCII where the tables of Unicode 3.2 that Java's IDN reads decide: signs unassigned in
# 3.2, the bidi rule, foldings that today's lower case does not make, and decompositions corrected after 3.2.
IDN_PROBES = [
    'a@\u1e9e.de', 'a@\u0221.com', 'a@\u0237.com', 'a@b\U0001f600', 'a@\u05d0\u05b0.com', 'a@\u0627\u064b.com',
    'a@\u05de\u05d1\u05d7\u05df1.com', 'a@a\u05d3\u05d5\u05d2\u05de\u05d4.com', 'a@\u05d3\u05d5\u05d2\u05de\u05d4.com',
    'a@\u05d0\u10ad\u05d0', 'a@\u10ad.ge', 'a@\u13a0.us', 'a@\u05d0\u0345\u05d0', 'a@\u1f80.gr', 'a@\u0131.tr',
    'a@xn--bch\u0131er-kva.ch', 'a@x\U0002f868.cn', 'a@x\U0002f9bf.cn', 'a@\ufb4a\u0629', 'a@\ufed9\U0001d400\u0308\u05e0',
    'a@b\u00ad.de', 'a@\u00adb.de', 'a@\u200b.de', 'a@' + '\u00fc' * 1001 + '.de', 'a@' + 'a' * 1000 + '\u00fc.de',
    'a@' + '\u4e00' * 64 + '.cn', 'a@' + '\u00fc' * 59 + '.de',
]
for prop, values in LONG_PROBES.items():
    PROBES[prop] = PROBES[prop] + values
PROBES['email'] = PROBES['email'] + IDN_PROBES


def contract():
    lines = ['openapi: 3.1.0', 'info: { title: Forms, version: 1.0.0 }', '', 'paths:', '  /forms:', '    post:',
             '      requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Form" } } } }',
             '      responses: { "201": { description: Created, content: { application/json: { schema: { $ref: "#/components/schemas/Form" } } } } }',
             '', 'components:', '  schemas:', '    Form:', '      type: object', '      required: [id]', '      properties:',
             '        id: { type: string, readOnly: true }']
    lines += [f'        {prop}: {{ type: string, format: {name} }}' for prop, name in FORMATS.items()]
    return '\n'.join(lines) + '\n'

open('fixtures/formats/openapi.yaml', 'w', encoding='utf-8').write(contract())
path = 'cases.json'
document = json.load(open(path, encoding='utf-8'))
document['cases'] = [case for case in document['cases'] if not case['name'].startswith('formats-')]
for prop, values in PROBES.items():
    requests = [dict(method='POST', path='/forms', body=json.dumps({prop: value}, ensure_ascii=False), words=False)
                for value in values]
    document['cases'].append(dict(name='formats-' + prop, weave='conformance/http/fixtures/formats/weave.yaml',
                                  requests=requests))
json.dump(document, open(path, 'w', encoding='utf-8'), indent=2, ensure_ascii=False)
open(path, 'a', encoding='utf-8').write('\n')
