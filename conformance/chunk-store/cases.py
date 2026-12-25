"""Writes the shared cases of the stores of chunks: a versioned source and the checkpoints of a run.

Run from conformance/chunk-store with python3 -I cases.py; then let the Java build write the answers
(ChunkStoreCasesTest with -Dconformance.write=true).
"""
import json
import random

SEED = 20261225
GENERATED = 120
RUNS = ['r1', 'r2', 'r3']
IDS = ['A', 'B', 'C', 'D', 'E']
ODD_PRICES = ['abc', '', '1e', 'NaN', 'Infinity', ' 4 ', '+5', '.5', '5.', '1e3', '1E+3', '1E-2', '-0', '1.10',
    '1.1', '0E+5000', '1E+999', '1E+1000', '1E-1000', '1E-1001', '1' * 1000, '1' * 1001, '0.' + '0' * 999 + '1', '1e99999999999']
PRICES = ['0', '1', '1.0', '1.001', '2.502', '-3', '10', '9.99', '100000000000000000000.5']


def put(item, price):
    return {'do': 'put', 'id': item, 'price': price}


def remove(item):
    return {'do': 'remove', 'id': item}


def open_run(run):
    return {'do': 'open', 'run': run}


def request(run, token, limit=1):
    return {'do': 'request', 'run': run, 'token': token, 'limit': limit}


def finish(run, token):
    return {'do': 'finish', 'run': run, 'token': token}


def cancel(run):
    return {'do': 'cancel', 'run': run}


def collect():
    return {'do': 'collect'}


def checkpoint(run, token='first'):
    return {'do': 'checkpoint', 'run': run, 'token': token}


def load(run):
    return {'do': 'load', 'run': run}


def state(revision, phase='READING', token='first', checkpoint_text=None, result=None):
    return {'revision': revision, 'phase': phase, 'token': token, 'checkpoint': checkpoint_text, 'result': result}


def commit(run, expected, following):
    return {'do': 'commit', 'run': run, 'expected': expected, 'next': following}


def written():
    """The cases that the Java test of the stores went through, step by step, and their edges."""
    early = [put('A', '1.001'), put('B', '2.502'), put('C', '2.502'), open_run('early'), checkpoint('early'),
        request('early', 'first'), request('early', 'wrong-token'), put('A', '8'), remove('B'), put('D', '4'),
        open_run('late'), put('C', '9'), collect(), open_run('early'), request('early', 'first', 2),
        request('early', 'next'), collect(), request('early', 'next'), collect(), finish('early', 'last'),
        finish('early', 'last'), collect(), request('late', 'first', 10), finish('late', 'last'), collect(),
        open_run('cancelled'), remove('A'), remove('C'), remove('D'), collect(), cancel('cancelled'), collect(),
        request('cancelled', 'first'), cancel('cancelled'), open_run('empty'), request('empty', 'first'),
        finish('empty', 'last'), request('empty', 'first'), cancel('empty')]
    return [
        {'name': 'the-test-of-java', 'steps': early},
        {'name': 'limits', 'steps': [put('A', '1'), open_run('r'), request('r', 'first', 0), request('r', 'first', -1),
            request('r', 'first', 2147483647), request('r', 'first', 2147483646)]},
        {'name': 'finish-too-early', 'steps': [put('A', '1'), put('B', '2'), open_run('r'), finish('r', 'first'),
            request('r', 'first'), finish('r', 'last'), finish('r', 'next')]},
        {'name': 'unknown-run', 'steps': [checkpoint('r', 'x'), load('r'), commit('r', state(0), state(1))]},
        {'name': 'order-of-prices', 'steps': [put(item, price) for item, price in zip(IDS, PRICES)]
            + [open_run('r'), request('r', 'first', 10)]},
        {'name': 'same-price-by-id', 'steps': [put('B', '1'), put('A', '1.0'), put('C', '1.00'), open_run('r'),
            request('r', 'first', 10)]},
        {'name': 'checkpoints', 'steps': [checkpoint('r', 'one'), load('r'), checkpoint('r', 'one'),
            checkpoint('r', 'two'), commit('r', state(0, token='one'), state(1, token='t2', checkpoint_text='c')),
            load('r'), commit('r', state(0, token='one'), state(1, token='t3')),
            commit('r', state(1, token='t2'), state(3, token='t4')),
            commit('r', state(1, token='t2'), state(2, 'FINAL_PENDING', 't5', 'c', 'r')), load('r'),
            commit('r', state(2, 'FINAL_PENDING', 't5', 'c', 'r'), state(3, 'DONE', 't5', 'c', 'r')), load('r')]},
        {'name': 'states-refused', 'steps': [checkpoint('r', 'one'),
            commit('r', state(-1, token='one'), state(0, token='one')),
            commit('r', state(0, token='one'), state(1, 'FINAL_PENDING', 'x', None, 'r')),
            commit('r', state(0, token='one'), state(1, 'READING', 'x', 'c', 'r'))]},
        {'name': 'texts-refused', 'steps': [put('\ud800', '1'), put('?', '2'), put('\ufffd', '3'), put('a\u0000b', '4'),
            put('\U0001f600', '5'), remove('\udc00'), open_run('\u0000'), open_run('r'), request('r', 'first', 10),
            checkpoint('x\ud800y', 'one'), checkpoint('r', 'a\u0000'), checkpoint('r', 'one'),
            commit('r', state(0, token='one'), state(1, token='t\ud800')),
            commit('r', state(0, token='one'), state(1, token='t', checkpoint_text='c\u0000')),
            commit('r', state(0, token='one'), state(1, token='t', checkpoint_text='\U0001f600')), load('r')]},
        {'name': 'prices', 'steps': [put('p' + str(number), price) for number, price in enumerate(ODD_PRICES)]
            + [open_run('r'), request('r', 'first', 100)]},
        {'name': 'malformed', 'steps': [put('A', '1'), open_run('r'), {'do': 'request', 'run': 'r', 'token': 'first', 'limit': 1.5},
            {'do': 'request', 'run': 'r', 'token': 'first', 'limit': 4294967297}, {'do': 'request', 'run': 'r', 'token': 'first', 'limit': '2'},
            {'do': 'put', 'id': 5, 'price': '1'}, {'do': 'put', 'id': 'B', 'price': 1}, {'do': 'put'}, {'do': 'open', 'run': 7},
            {'do': 'jump'}, checkpoint('r', 'one'),
            commit('r', state(0, 'BOGUS', 'one'), state(1, token='t')),
            commit('r', state(9007199254740993, token='one'), state(9007199254740994, token='t')),
            commit('r', state(0.5, token='one'), state(1, token='t')),
            {'do': 'commit', 'run': 'r', 'expected': state(0, token='one')}, load('r')]},
    ]


def generated(chance):
    steps = []
    opened = set()
    for _ in range(chance.randint(4, 30)):
        run = chance.choice(RUNS)
        kind = chance.choice(['put', 'put', 'remove', 'open', 'request', 'request', 'request', 'finish', 'cancel', 'collect'])
        if kind in ('request', 'finish', 'cancel') and run not in opened:
            kind = 'open'
        if kind == 'open':
            opened.add(run)
        if kind == 'put':
            steps.append(put(chance.choice(IDS), chance.choice(PRICES)))
        elif kind == 'remove':
            steps.append(remove(chance.choice(IDS)))
        elif kind == 'open':
            steps.append(open_run(run))
        elif kind == 'request':
            steps.append(request(run, chance.choice(['first', 'next', 'next', 'last', 'wrong']), chance.randint(1, 3)))
        elif kind == 'finish':
            steps.append(finish(run, chance.choice(['last', 'last', 'next', 'first'])))
        elif kind == 'cancel':
            steps.append(cancel(run))
        else:
            steps.append(collect())
    return steps


def main():
    chance = random.Random(SEED)
    cases = written() + [{'name': 'generated-%d' % number, 'steps': generated(chance)} for number in range(GENERATED)]
    with open('cases.json', 'w', encoding='utf-8') as file:
        json.dump({'cases': cases}, file, indent=2)
        file.write('\n')


main()
