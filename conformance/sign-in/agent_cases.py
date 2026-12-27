"""Writes the shared cases of an access token of the provider, which an agent brings to the door for agents, or a
program to a resource.

Run from conformance/sign-in with python3 -I agent_cases.py; then let the Java build write the answers
(SignInCasesTest with -Dconformance.write=true). The cases replace the earlier agent-* and program-* entries.
"""
import json

CASES = 'cases.json'
LONG = 'Bearer ' + 'a' * 16_400
# The text by which a case writes a JSON null; a null of its own takes a member away.
NULL = '{null}'
# Its base64url holds a dash and an underscore, so another spelling changes the part.
WITH_DASH_AND_UNDERSCORE = '???>>>'


def token(name, **part):
    return {'name': 'agent-' + name, 'accessToken': part}


def claims(label, **changes):
    return token(label, claims=changes)


def header(name, **changes):
    return token(name, header=changes)


def program(label, **changes):
    """A token that a program got for itself, as Keycloak writes one, for a program that the application admits."""
    named = changes.get('azp', 'approval-robot')
    account = 'service-account-' + (named if isinstance(named, str) else 'approval-robot').lower()
    return claims('program-' + label, **{**{'sub': 'a0b1', 'name': None, 'realm_access': None, 'azp': 'approval-robot',
        'preferred_username': account}, **changes})


def said(name, authorization):
    return {'name': 'agent-' + name, 'accessToken': {}, 'authorization': authorization}


def call(name, path='GET /ui/person.json', **parts):
    """A program that brings a token, made for the application and not for the door, to a path that is no door."""
    return {'name': 'program-' + name, 'call': path, 'accessToken': {}, **parts}


def program_cases():
    itself = {'sub': 'a0b1', 'azp': 'approval-robot', 'name': None, 'realm_access': None, 'preferred_username': 'service-account-approval-robot'}
    unknown = {**itself, 'azp': 'robot', 'preferred_username': 'service-account-robot'}
    expenses = 'GET /expenses'
    made = [call('for-a-person'), call('itself', accessToken={'claims': itself}),
        call('itself-not-admitted', accessToken={'claims': unknown}),
        call('itself-by-grant', accessToken={'claims': {'gty': 'client-credentials'}}),
        call('without-token', authorization=''), call('basic', authorization='Basic {token}'),
        call('lower-case', authorization='bearer {token}'), call('no-token-after-bearer', authorization='Bearer x'),
        call('beside-a-cookie', cookie='session=other'), call('wrong-beside-a-cookie', cookie='session=other', authorization='Bearer x')]
    for label, audience in [('door', '{application}/mcp'), ('slash', '{application}/'), ('client', 'expenses'),
            ('among', ['x', '{application}']), ('path', '{application}/expenses')]:
        made.append(call('audience-' + label, accessToken={'claims': {'aud': audience}}))
    for label, changes in [('id-token', {'nonce': 'x'}), ('expired', {'exp': '{now-90}'}), ('no-subject', {'sub': None}),
            ('blank-subject', {'sub': ' '}), ('other-issuer', {'iss': '{elsewhere}'})]:
        made.append(call(label, accessToken={'claims': changes}))
    return made + [call('unknown-key', accessToken={'key': 'unknown'}),
        dict(call('keys-status-500'), keys={'status': 500, 'text': '{}'}),
        call('lists', expenses), call('itself-lists', expenses, accessToken={'claims': itself}),
        call('without-roles-lists', expenses, accessToken={'claims': {'realm_access': None}}),
        call('without-token-lists', expenses, authorization=''),
        call('wrong-lists', expenses, authorization='Bearer x'),
        # Without a cookie, a change need not say which page it comes from.
        call('changes', 'POST /expenses', body={'title': 'Train', 'amount': 12.5}),
        call('at-the-door', 'POST /mcp', body={})]


def cases():
    made = [token('works'), said('none', ''), said('basic', 'Basic {token}'), said('lower-case', 'bearer {token}'),
        said('spaces', 'Bearer   {token}  '), said('no-space', 'Bearer{token}'), said('too-long', LONG),
        said('two-tokens', 'Bearer {token} {token}')]
    for typ in ['JWT', 'jwt', 'application/at+jwt', 'AT+JWT', None, 'id+jwt', '', 'JOSE']:
        label = {None: 'none', '': 'empty'}.get(typ, typ).replace('/', '-').replace('+', '-')
        made.append(header('typ-' + label, typ=typ))
    for typ in ['ID', 'id', '\u0130D', '\u0131d', 'IDs', 'Bearer']:
        made.append(claims('claim-typ-' + typ.encode('unicode_escape').decode().replace('\\', ''), typ=typ))
    for name in ['nonce', 'at_hash', 'c_hash']:
        made.append(claims('with-' + name, **{name: 'x'}))
    made.append(claims('with-nonce-null', nonce=None))
    for label, audience in [('client', 'expenses'), ('list', ['{application}/mcp']), ('among', ['x', '{application}/mcp']),
            ('slash', '{application}/mcp/'), ('application', '{application}'), ('none', None), ('number', 5),
            ('empty', []), ('elsewhere', '{elsewhere}/mcp')]:
        made.append(claims('audience-' + label, aud=audience))
    for label, expiry in [('past-in-skew', '{now-30}'), ('past', '{now-90}'), ('none', None), ('text', 'soon'),
            ('decimal', 9999999999.5)]:
        made.append(claims('expiry-' + label, exp=expiry))
    for label, start in [('in-skew', '{now+30}'), ('future', '{now+90}'), ('past', '{now-3600}')]:
        made.append(claims('not-before-' + label, nbf=start))
    for label, issuer in [('other', '{elsewhere}'), ('none', None), ('secure', '{secureIssuer}'), ('slash', '{issuer}/')]:
        made.append(claims('issuer-' + label, iss=issuer))
    made += [claims('subject-none', sub=None), claims('subject-empty', sub=''), claims('subject-blank', sub=' \u2003'),
        claims('subject-number', sub=4711), claims('subject-clients', sub='4711@clients'),
        claims('subject-is-client-id', client_id='4711'), claims('subject-is-azp', azp='4711'),
        claims('subject-is-appid', appid='4711'), claims('subject-is-oid', oid='4711'),
        claims('subject-is-oid-with-scope', oid='4711', scp='read'), claims('idtyp-app', idtyp='app'),
        claims('idtyp-user', idtyp='user'), claims('grant-dash', gty='client-credentials'),
        claims('grant-underscore', gty='client_credentials'), claims('grant-list', gty=['client_credentials']),
        claims('service-account', preferred_username='service-account-robot'),
        claims('no-roles', realm_access=None), claims('lead', realm_access={'roles': ['LEAD']})]
    made += [program('admitted'), program('named-twice', client_id='approval-robot'),
        program('named-null', client_id=NULL), program('as-auth0', sub='approval-robot@clients',
            gty='client-credentials', preferred_username=None),
        program('as-entra', sub='a0b1', oid='a0b1', idtyp='app', azp=None, appid='approval-robot', preferred_username=None),
        program('other-role-in-token', azp='importer', realm_access={'roles': ['LEAD']}),
        program('not-admitted', azp='robot'), program('other-case', azp='Approval-Robot'),
        program('with-space', azp='approval-robot '), program('two-names', client_id='importer'),
        program('no-name', azp=None), program('name-list', azp=['approval-robot']),
        program('name-number', azp=5, idtyp='app'), program('subject-is-name', sub='approval-robot', preferred_username=None),
        program('account-of-another', preferred_username='service-account-sam', realm_access={'roles': ['STAFF']}),
        program('without-a-sign', preferred_username=None, realm_access={'roles': ['STAFF']}),
        program('subject-none', sub=None), program('subject-blank', sub=' '),
        program('audience-client', aud='expenses'), program('past', exp='{now-90}'), program('id-token', nonce='x'),
        program('a-person', name='Sam Staff', preferred_username='sam', realm_access={'roles': ['STAFF']})]
    made += [token('key-unknown', key='unknown'), token('key-short', key='short'), token('key-none', key='none'),
        token('key-ec', key='published-ec', header={'alg': 'ES256'}), token('alg-hs256', header={'alg': 'HS256'}),
        token('alg-none', header={'alg': 'none'}, key='none'), token('crit', header={'crit': ['exp']}),
        token('b64', header={'b64': False, 'crit': ['b64']}), token('kid-other', header={'kid': 'other'}),
        token('text-garbage', text='garbage'), token('text-three-parts', text='a.b.c'),
        token('text-five-parts', text='a.b.c.d.e')]
    made += [dict(token('keys-status-500'), keys={'status': 500, 'text': '{}'}),
        dict(token('keys-no-json'), keys={'text': 'garbage'}),
        dict(token('keys-silent'), keys={'silent': True})]
    made += unplain(token, 'agent-') + [dict(token('enc-keys-silent', header={'enc': 'A128GCM'}), keys={'silent': True}),
        claims('expiry-null', exp=NULL), claims('name-null', name=NULL)]
    made += unplain(id_token, 'id-token-')
    return made


def id_token(name, **part):
    return {'name': 'id-token-' + name, 'idToken': part}


def unplain(make, prefix):
    """Tokens that are not written plainly, which both builds refuse before they read the keys."""
    made = [make('header-' + label, header={member: value}) for label, member, value in [('enc', 'enc', 'A128GCM'),
        ('enc-null', 'enc', NULL), ('jwk', 'jwk', {}), ('x5c', 'x5c', [5]), ('jku', 'jku', 'http://a b'),
        ('x5u', 'x5u', 'https://example.org/x'), ('crit-empty', 'crit', []), ('crit-null', 'crit', NULL),
        ('b64-true', 'b64', True)]]
    made += [make('spelling-' + spelling, spelling=spelling, claims={'x': WITH_DASH_AND_UNDERSCORE})
        for spelling in ['standard', 'signature-standard', 'stray', 'pairs']]
    made.append(make('audience-null-inside', claims={'aud': ['{application}/mcp' if prefix == 'agent-' else 'expenses', NULL]}))
    return made


def main():
    with open(CASES, encoding='utf-8') as file:
        all_cases = json.load(file)
    written = cases() + program_cases()
    names = {case['name'] for case in written}
    kept = [case for case in all_cases['cases'] if not case['name'].startswith(('agent-', 'program-')) and case['name'] not in names]
    all_cases['cases'] = kept + written
    with open(CASES, 'w', encoding='utf-8') as file:
        json.dump(all_cases, file, indent=2, ensure_ascii=False)
        file.write('\n')


main()
