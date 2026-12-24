---
title: Binding rules in Node as Java does
status: run
date: 2026-12-24
---

# Binding rules in Node as Java does

This file records the check that Node's `compileRules` binds rules to a resource as Java's `Rules.bind` does.
It does not claim that Node runs a bound rule at a request: that belongs to slice S3.

## Question and hypothesis

- **Question.** Does Node answer every weave file that binds rules with the same model and the same problems as Java?
- **Hypothesis.** It does, on every case of `bind_cases.py`.
- **Measure.** The count of cases whose answer differs from Java's. The aim is 0.
- **Stop.** Any difference stops the merge; it becomes a finding, gets a fix and keeps its case.

## The oracle

Binding is a list of rejection rules, not an algebra, so no generated law and no oracle of its own judge it.
Java's build is the oracle: `DeclarationsCasesTest` with `-Dconformance.write=true` writes each answer, and a person reviews them.
This is my own decision, by the rule of 2026-12-14: a part with many rejection rules gets a spec oracle, and here Java's `Rules.bind` is the spec that `docs/rules.md` names.

## The cases

`bind_cases.py` writes 95 weave files under `fixtures/bind/` and their entries in `cases.json`. Each changes one thing of a binding that fits, so that it reaches one check of `Rules.bind`:

- hooks and points (7), the selection of a rule, a composition or a version, `allow` and the inputs (12);
- sources: proposed, stored and context, with their kinds, bounds and enumerations (22);
- JsonLogic sources (9), outputs (15), examples (20), versioned bindings with pins and an archive (9);
- weave files that cannot be read at all (3).

The base contract lies in `fixtures/bind/base/`; the versioned cases borrow `example/versioned-renewal/`.

## Limits

- The weave schema allows only scalars in `context`. A context fact of a record or null cannot reach a binding, so no case holds one.
- Core reads YAML numbers as doubles of JavaScript. A context fact `5.0` or a number of more than 17 digits may read otherwise than in Java's BigDecimal; no case holds one.
- Case 63 meant to set a rule's output by an action; Java refuses it first, since the action is not in the contract. The conflict itself is not reached.

## Record

- **The order was broken.** The answers of the first 95 cases were written by Java and Node ran on them before a blind review of the case list. This is recorded as it happened. Node passed every case: 135 of 135 with the 40 earlier cases. Cases that a review adds are frozen before Node runs on them.
- Hashes of the run: `bind_cases.py` 9f5d0fba…, `cases.json` 962a4db3….
