# Laws of the JsonLogic provider, stated before the run

This file is a pre-registration, as [LAWS.md](LAWS.md) is one for single rules and [VERSIONS.md](VERSIONS.md) for versions. It states what Node's port of the JsonLogic provider must keep, how the cases are generated, what is measured, and when a run fails.
Version 1 was written on 2026-12-24, before any build had run a line of `jsonlogic.jsonl`. Node's port does not exist yet; it is written from the sources of Java's `JsonLogicProvider` and of json-logic-java 1.1.0 after this version. The generator is written from this file alone and shares no code with either build.
From the freeze of section 4 on, a change is an amendment at the end of this file, with its date and reason. A line above the amendments must then not be rewritten.

## 1. The question

Does Node's JsonLogic provider accept the same documents and answer the same value, or the same refusal, as Java's `JsonLogicProvider`, on the same contracts and facts?

stibe decided on 2026-12-24 that Node runs JsonLogic by a port of its own that answers as json-logic-java 1.1.0 does, with no new dependency. docs/rules.md says that this library "executes the explicitly selected formula with its own JavaScript-style arithmetic", so the library's behaviour is the definition, not a choice. This file therefore does not judge whether the library follows the JsonLogic specification of jsonlogic.com; where they differ, the library stands.

An answer is a value as canonical JSON text, or `invalid` with its stage, as LAWS.md §1 defines it. `compile` covers the construction of a provider: the contracts and the document. `evaluate` covers a run: binding the facts, evaluating the document and checking the result.

## 2. Hypotheses

- **H1.** On every line of `jsonlogic.jsonl`, Node gives the answer that Java's `JsonLogicProvider` wrote.
- **H2.** On every line whose `class` section 4 states, Java's answer has that class. Here an independent oracle, the generator, judges Java too.
- **H3.** The laws of section 3 hold in both builds on these lines.

## 3. The laws

A provider is built from a document, the text of one JSON value; named inputs, each with a scalar type; and the type of its result. A run takes facts by name.

| Law | Statement |
|---|---|
| J1 Contracts | Every input and the result must have a scalar type: `string`, `number`, `integer` or `boolean`, nullable or not. An `array` or `object` type is `invalid` at `compile`. |
| J2 Document | The document is accepted at `compile` only when all of section 3.1 holds; otherwise it is `invalid` at `compile`. |
| J3 Facts | A run binds exactly the inputs: a missing or an extra fact, or a fact that its type refuses, is `invalid` at `evaluate`. A number fact must be a terminating decimal that equals, as a value, the decimal that Java's `Double.toString` writes for its nearest double, and, when it is an integer, be at most 2^53 - 1 in magnitude; else `invalid` at `evaluate`. So `0.1` and `0.100` pass, and `1/3` and `0.10000000000000001` do not. |
| J4 Evaluation | The document is evaluated as json-logic-java 1.1.0 evaluates it, on a mapping from each input's name to its fact, a number as the double of section J3. Every failure of the evaluation, whatever the library throws, is `invalid` at `evaluate` (Q4). |
| J5 Result | A number result must be finite, and when it is an integer at most 2^53 - 1 in magnitude; it answers the decimal of Java's `Double.toString` of that double, exactly. Any result is then checked against the result's type, as a rule's result is; a refused result is `invalid` at `evaluate`. A list or a mapping as result is refused by every scalar type. |
| J6 Purity | A run has no effect outside its answer: the operator `log` is refused at `compile`, so nothing is written to a console. Two runs of one provider on the same facts give the same answer. |

### 3.1 The document

- **Grammar.** The text is JSON as Gson 2.14 reads it in its strict mode: one value, with white space of space, tab, line feed and carriage return around tokens; `true`, `false` and `null` in lower case; numbers of the grammar `-?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?`; texts in double quotes, with the escapes `\"`, `\\`, `\/`, `\b`, `\f`, `\n`, `\r`, `\t` and `\u` with four hex digits of either case. A raw character below U+0020 inside a text is accepted (Q1). No comment, no trailing comma, no byte order mark, no text after the value.
- **Nesting.** Arrays and objects nest at most 255 levels deep (Q2).
- **Operators.** Every object holds exactly one member, and its name, after its escapes are read, is one of the 34 operators `var`, `+`, `-`, `*`, `/`, `%`, `min`, `max`, `>`, `>=`, `<`, `<=`, `if`, `?:`, `==`, `!=`, `===`, `!==`, `!`, `!!`, `and`, `or`, `map`, `filter`, `reduce`, `all`, `some`, `none`, `merge`, `in`, `cat`, `substr`, `missing` and `missing_some`. So an object with two members, also two of one name, or with none, is refused.
- **Argument counts.** The count of an operator's arguments is the length of its member's value when that is an array, and 1 otherwise. `==`, `!=`, `===`, `!==`, `map`, `filter`, `all`, `some` and `none` take exactly 2; `substr` takes 2 or 3; `reduce` takes 3; `and` and `or` take at least 1; `missing_some` takes at least 2; `var` takes at most 2. Every other operator takes any count.
- **Numbers.** Every number of the text, read as an exact decimal, must equal as a value the decimal that Java's `Double.toString` writes for its nearest double, and when it is an integer, its magnitude must be at most 2^53 - 1. The decimal's scale, its count of fractional digits less its exponent, must lie between -2^31 and 2^31 - 1, as Java's `BigDecimal` holds it (Q3). So `0.1` and `0e2147483648` are accepted, and `0.10000000000000001`, `1e400`, `9007199254740993` and `0e2147483649` are refused.

### 3.2 Places where the library decides

The library is the definition, but a reader of docs/rules.md cannot see what it does at the places below. Java's behaviour stands at each, except Q4, where Java's provider answers a library failure in two ways. A person decides them before the freeze, and docs/rules.md then states each. Lines of section 4 test each.

- **Q1.** A raw control character inside a text of the document is accepted, as Gson's strict mode accepts it.
- **Q2.** The document nests at most 255 levels, Gson's limit.
- **Q3.** A number of the document is judged as an exact decimal with a scale that Java's `BigDecimal` can hold.
- **Q4.** Every failure of the library during a run is `invalid` at `evaluate`. Java's provider turned the library's own exceptions into a refusal, but let a `NullPointerException` (`cat` of `null`, `substr` of `null`) and a `StringIndexOutOfBoundsException` (`substr` past the end) pass as they are. It now refuses them alike.
- **Q5.** The library's equality stands: `==` compares two numbers by `Double.equals`, so `0` and `-0` differ and `NaN` equals itself; `===` compares numbers by value; a text and a number by Java's `Double.parseDouble` of the trimmed text, with an empty text as `0`.
- **Q6.** A number becomes text, in `cat`, `in` and `substr`, by Java's `Double.toString`, such as `1.0E7` and `1.0E-4`; `cat` alone writes a double whose text ends in `.0` as an integer. A list becomes text as Java's `List.toString` writes it, such as `[1.0, a]`.
- **Q7.** A text becomes a number, in arithmetic and comparison, by Java's `Double.parseDouble`: white space trimmed, `NaN`, `Infinity`, hexadecimal such as `0x1p3`, and a suffix `d` or `f` are read; an unreadable text makes arithmetic answer `null` and a comparison `false`.
- **Q8.** `missing` counts a fact whose value is `null` as present. `var` splits its path at each `.` as Java's `String.split` does, dropping empty parts at the end, and reads an index into a list by `Integer.parseInt`, so `+1` and digits of other scripts are indices.
- **Q9.** Numbers are doubles throughout, so `{"+": [0.1, 0.2]}` answers `0.30000000000000004`, which is then that exact decimal.

## 4. The cases

`generator/jsonlogic.py`, with a fixed seed, writes `jsonlogic.jsonl`. A line holds an `id`, the `law`, a `group`, a `label`, the `document` as text, the `inputs` as a mapping from a name to a type, the `returns` type, and the `facts` as JSON. A type is `string`, `number`, `integer`, `boolean`, `array` or `object`, with a trailing `?` when it is nullable. A number fact keeps its text.

The generator writes no answer. Java's provider answers each line by `WriteJsonLogicAnswers`, which writes `expected` or `invalid` into the file; it must run after every run of the generator. Where the generator states a `class`, it is its own judgement by sections 3 and 3.1, made without Java: `compile` or `evaluate` for a refusal, `value` for an answer. The writer stops when Java's answer has another class, so such a line is a finding about Java or the generator before the freeze.

The groups, with their least counts:

| Group | Least lines | What it draws |
|---|---|---|
| contracts | 40 | each scalar and non-scalar type as an input and as the result, nullable or not (J1) |
| grammar | 300 | texts at each rule of the grammar of 3.1: white space, literals, number forms, escapes, raw control characters, trailing text, comments, byte order mark; each with its `class` (J2, Q1) |
| nesting | 40 | arrays and operators at 254, 255, 256 and deeper levels (J2, Q2) |
| operators | 200 | objects with zero, one and two members, duplicate names, every operator, names in other case or escaped (J2) |
| counts | 200 | each operator at counts 0 to 4 and as a non-array member (J2) |
| numbers | 300 | decimals near and past the double's precision, exponents near the scale's limits, zeros with exponents, integers near 2^53 (J2, Q3) |
| facts | 300 | missing, extra and refused facts, numbers that do or do not terminate, round-trip or reach 2^53 (J3) |
| operations | 1,500 | each operator at least 30 times, on literals, facts and nested operations drawn from pools of texts that Java reads as numbers (Q7), negative zero, `NaN` and infinities made by division, lists, `null`; each with a result type that accepts it and one that refuses it (J4, J5, Q4 to Q9) |
| compositions | 800 | random documents of nested operators, depth at most 6, on two to four facts (J4, J5) |
| repeats | 50 | a document and facts of an earlier line, run twice by one provider (J6) |

The generator then checks its counts and writes each line's `group`. The freeze records the file's SHA-256 and that of the generator, the writer's commit, and Python's version.

## 5. The measure and the stop

- **Measure.** The count of lines on which Node's answer differs from the written answer: a value as canonical text, a refusal by its stage. Each line is timed, in Node and in Java's test, and a line slower than 2 seconds counts as a difference.
- **Stop.** A run with a difference is a finding. It is recorded as an amendment with its cause, and the fix is judged by the same lines. A line is never removed or changed to make a run pass; a wrong answer of Java's is an amendment that names the line and Java's fix.
- **H2 fails** when the writer stops on a line of a stated class; this is settled before the freeze, by a fix of Java or of the generator, recorded here.

## 6. What this does not claim

- It does not claim that json-logic-java 1.1.0 follows the JsonLogic specification, nor that Node answers as json-logic-js does.
- It covers only the drawn lines; an operator's behaviour that no line reaches is a claim of the port's code, not of this test.
- It does not judge how a rule document names a provider, nor how a rule reads its result; that is the binding of S1.
- It does not bound the work of a document: a document is written by the rule's author, not by a fact, so its cost is the author's. The facts are scalars, so no fact can make a list longer.
