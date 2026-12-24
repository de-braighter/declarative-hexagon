# Laws of the JsonLogic provider, stated before the run

This file is a pre-registration, as [LAWS.md](LAWS.md) is one for single rules and [VERSIONS.md](VERSIONS.md) for versions. It states what Node's port of the JsonLogic provider must keep, how the cases are generated, what is measured, and when a run fails.
Version 1 was written on 2026-12-24, before any build had run a line of `jsonlogic.jsonl`. An independent review judged it blind ([review-jsonlogic-1.md](review-jsonlogic-1.md)); version 2 took in its required changes, and this is version 3, which takes in those of its re-check.
Node's port is written from the sources of Java's `JsonLogicProvider` and of json-logic-java 1.1.0. The generator is written from this file alone and shares no code with either build.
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
| J3 Facts | A line writes a number fact as a JSON number, and a fact that JSON cannot write, such as 1/3, as `{"$number": "1/3"}`, as LAWS.md §1 writes values; a fact `-0` is the rational 0, so it binds as +0 (Q20). A run binds exactly the inputs: a missing or an extra fact, or a fact that its type refuses, is `invalid` at `evaluate`. A number fact must be a terminating decimal that equals, as a value, the decimal that Java's `Double.toString` writes for its nearest double, and, when it is an integer, be at most 2^53 - 1 in magnitude; else `invalid` at `evaluate`. So `0.1` and `0.100` pass, and `1/3` and `0.10000000000000001` do not. |
| J4 Evaluation | The document is evaluated as json-logic-java 1.1.0 evaluates it, on a mapping from each input's name to its fact, a number as the double of section J3. Every failure of the evaluation, whatever the library throws, is `invalid` at `evaluate` (Q4). |
| J5 Result | A number result must be finite, and when it is an integer at most 2^53 - 1 in magnitude; it answers the decimal of Java's `Double.toString` of that double, exactly, in the canonical form of LAWS.md §1, so `{"+": [0.1, 0.2]}` answers `{"$number": "7500000000000001/25000000000000000"}`. Any result is then checked against the result's type, as a rule's result is; a refused result is `invalid` at `evaluate`. A list or a mapping as result is refused by every scalar type. |
| J6 Purity | A run has no effect outside its answer: the operator `log` is refused at `compile`, so nothing is written to a console. Two runs of one provider on the same facts give the same answer. |

### 3.1 The document

- **Grammar.** The text is JSON as Gson 2.14 reads it in its strict mode: one value, with white space of space, tab, line feed and carriage return around tokens; `true`, `false` and `null` in lower case; numbers of the grammar `-?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?`; texts in double quotes, with the escapes `\"`, `\\`, `\/`, `\b`, `\f`, `\n`, `\r`, `\t` and `\u` with four hex digits of either case. A raw character below U+0020 inside a text is accepted (Q1). No comment, no trailing comma, no byte order mark, no text after the value.
- **Nesting.** Arrays and objects nest at most 255 levels deep (Q2).
- **Operators.** Every object holds exactly one member, and its name, after its escapes are read, is one of the 34 operators `var`, `+`, `-`, `*`, `/`, `%`, `min`, `max`, `>`, `>=`, `<`, `<=`, `if`, `?:`, `==`, `!=`, `===`, `!==`, `!`, `!!`, `and`, `or`, `map`, `filter`, `reduce`, `all`, `some`, `none`, `merge`, `in`, `cat`, `substr`, `missing` and `missing_some`. So an object with two members, also two of one name, or with none, is refused.
- **Argument counts.** The count of an operator's arguments is the length of its member's value when that is an array, and 1 otherwise. `==`, `!=`, `===`, `!==`, `map`, `filter`, `all`, `some` and `none` take exactly 2; `substr` takes 2 or 3; `reduce` takes 3; `and` and `or` take at least 1; `missing_some` takes at least 2; `var` takes at most 2. Every other operator takes any count.
- **Numbers.** Every number of the text, read as an exact decimal, must equal as a value the decimal that Java's `Double.toString` writes for its nearest double, and when it is an integer, its magnitude must be at most 2^53 - 1. The decimal's scale, its count of fractional digits less its exponent, must lie between -2^31 and 2^31 - 1, as Java's `BigDecimal` holds it (Q3). So `0.1` and `0e2147483648` are accepted, and `0.10000000000000001`, `1e400`, `9007199254740993` and `0e2147483649` are refused.

### 3.2 Places where the library decides

The library is the definition, but a reader of docs/rules.md cannot see what it does at the places below. Java's behaviour stands at each, except Q4, where Java's provider answered a library failure in two ways. A person decides them before the freeze, and docs/rules.md then states each. At least ten lines of section 4 test each, with the answer that its statement gives.

- **Q1.** A raw control character inside a text of the document is accepted, as Gson's strict mode accepts it.
- **Q2.** The document nests at most 255 levels, Gson's limit.
- **Q3.** A number of the document is judged as an exact decimal with a scale that Java's `BigDecimal` can hold.
- **Q4.** Every failure of the library during a run is `invalid` at `evaluate`. Java's provider turned the library's own exceptions into a refusal, but let a `NullPointerException` (`cat` or `substr` of `null`), a `StringIndexOutOfBoundsException` (`substr` whose index, once a negative index is counted from the end, lies past the end, or, with a length, still before the start) and an `IndexOutOfBoundsException` (`+` or `*` of an empty list) pass as they are, and a `StackOverflowError` of a mapping that holds itself. It now refuses each alike.
- **Q5.** `==` compares two numbers by `Double.equals`, so `0` and `-0` differ and `NaN` equals itself; `===` compares two numbers by value. A number and a text compare by Java's `Double.parseDouble` of the text, a text that is empty after Java's trim as `0`; a number and a Boolean as the number against 1 or 0.
- **Q6.** A number becomes text, in `cat`, `in` and `substr`, by Java's `Double.toString`, such as `1.0E7`, `1.0E-4` and `4.9E-324`; `cat` alone writes a double whose text ends in `.0` as an integer. A list becomes text as Java's `List.toString` writes it, so `{"cat": [[1, "a", null], ""]}` answers `[1.0, a, null]`; a single list argument is spread first (Q10), and its `null` then refuses `cat` (Q4).
- **Q7.** A text becomes a number, in arithmetic and comparison, by Java's `Double.parseDouble`: every character up to U+0020 is trimmed at either end; a sign may lead; `NaN` and `Infinity` are read; a hexadecimal number such as `0x1p3` needs its `p`; `1.` and `.5` are read; a suffix `d`, `D`, `f` or `F` may end a decimal or a hexadecimal number. An unreadable text makes arithmetic answer `null` and a comparison `false`.
- **Q8.** `missing` counts a fact whose value is `null` as present. `var` splits its path at each `.` as Java's `String.split` does, dropping empty parts at the end, and reads an index into a list by `Integer.parseInt`, so `+1` and decimal digits of other scripts in the BMP are indices.
- **Q9.** Numbers are doubles throughout, so `{"+": [0.1, 0.2]}` answers `0.30000000000000004`, which is then that exact decimal.
- **Q10. Spread.** An operator that evaluates its arguments first, every operator but `var`, `if`, `?:`, `and`, `or`, `map`, `filter`, `reduce`, `all`, `some` and `none`, takes the items of its one argument when that is a list: `{"!": [[0]]}` is `true` and `{"+": [[1, 2]]}` is `3`. `==`, `!=`, `===` and `!==` take exactly two arguments at load, so they never meet one list.
- **Q11. Arithmetic.** `-`, `/` and `%` read only their first two arguments, so `{"-": [10, 1, 1]}` is `9`, but every argument must be readable as a number. A unary `-` negates and a unary `/` answers `null`; an operator with no argument answers `null`. `+` and `*` read a list as its first item, again until no list is left, and refuse an empty list (Q4). A Boolean, `null` or, for the other operators, a list makes arithmetic answer `null`.
- **Q12. Comparison.** With three or more arguments every comparison is "between" on the first three, so `{"<": [1, 2, 3, 0]}` is `true` and `{">": [3, 2, 1]}` is `true`. Two texts compare as numbers, so `{"<": ["10", "9"]}` is `false`. `null`, a Boolean or a list makes it `false`. Fewer than two arguments load and are refused at `evaluate`.
- **Q13. Truth.** `null`, `false`, `0`, `-0`, `NaN`, the empty text and the empty list are false; a mapping is always true. `and` and `or` answer the operand that decides, not a Boolean.
- **Q14. Equality beyond Q5.** A text and a Boolean compare by the text's truth, so `{"==": ["false", true]}` is `true`. Any other two values that are not `null` are equal when both are false: `{"==": [[], 0]}` is `true` and `{"==": [[1], 1]}` is `false`. `===` compares lists item by item with `Double.equals`, so `[0]` and `[-0]` differ there.
- **Q15. `var`.** The default is evaluated first, without data, so `{"var": ["q", {"var": "x"}]}` answers `null`. A fact of `null` answers the default. A number key becomes an index by Java's `(int)` cast: toward zero, `NaN` as 0, and held at the least or largest `int` beyond their range, so `1.9` reads index 1; against the mapping of facts a number key answers the default. The key `""`, `null` or no key at all answers the whole mapping. An input whose name holds a `.` cannot be read by its name. A part of a path that is no index, on a list, is refused (Q4).
- **Q16. A mapping as text.** The mapping of facts becomes text as Java's `AbstractMap.toString` writes it, in the order of the inputs, such as `{x=0.0, y=null}`; inside `reduce` the mapping is `{current=…, accumulator=…}`, a `HashMap` in that order. A mapping that holds itself writes `(this Map)` there.
- **Q17. An operand that is no list.** `map` answers `[]` and `reduce` its initial value. `all` of `null` is `false`, as is `all` of `[]`; `some` and `none` of `null` are `false` and `true`. `filter`, `all`, `some` and `none` refuse any other value that is no list.
- **Q18. `substr`.** It counts UTF-16 code units, so it can split a character beyond U+FFFF into a lone surrogate. Its index and length must be numbers, so `"1"` is refused, and each becomes an `int` by Java's `(int)` cast, as Q15 states; the end, the index plus the length, is an `int` sum that wraps, so `{"substr": ["abcdef", 1, 2147483647]}` answers the empty text, `{"substr": ["abcdef", {"/": [0, 0]}]}` answers `abcdef` and `{"substr": ["abcdef", -1e10]}` the empty text.
- **Q19. `missing`.** A key that is a number is never present and is answered as a number. On data that is no mapping, such as an item inside `map`, `missing` answers its arguments, and `missing_some` its list when its first argument, as an `int`, is above 0, and `[]` otherwise. The first argument of `missing_some` must be a number.
- **Q20. Negative zero.** A literal `-0` of the document is −0, while a fact `-0` binds as +0, so with the fact `x` = `-0`, `{"==": [{"var": "x"}, -0]}` is `false`. A result of −0 answers 0.

## 4. The cases

`generator/jsonlogic.py`, with a fixed seed, writes `jsonlogic.jsonl`. A line holds an `id`, the `law`, a `group`, a `label`, the `document` as text, the `inputs` as a mapping from a name to a type, the `returns` type, and the `facts` as JSON, as J3 writes them. A type is `string`, `number`, `integer`, `boolean`, `array` or `object`, with a trailing `?` when it is nullable.

A line's answer has one of three sources, which its `oracle` names:

- **`generator`.** The generator judges the line by sections 3, 3.1 and J3 alone, without Java, and writes its `class`: `compile` or `evaluate` for a refusal, `value` for an answer. This holds for the groups contracts, grammar, nesting, operators, counts, numbers and facts.
- **`decision`.** The generator writes the `expected` answer, or `invalid` with its stage, that the statement of a place of section 3.2 gives. This holds for the group places.
- **`java`.** Java's provider is the only judge. This holds for the groups operations, compositions and repeats.

Java's provider answers every line by `WriteJsonLogicAnswers`, which writes `expected` or `invalid` into the file; it must run after every run of the generator. The writer stops when Java's answer differs from a `decision` line's answer or from a `generator` line's class, and when Java throws anything that is no refusal of the provider. Such a stop is a finding about Java or the generator before the freeze, recorded in this file.

The groups, with their least counts:

| Group | Oracle | Least lines | What it draws |
|---|---|---|---|
| contracts | generator | 40 | each scalar and non-scalar type as an input and as the result, nullable or not (J1) |
| grammar | generator | 300 | texts at each rule of the grammar of 3.1: white space, literals, number forms, escapes, raw control characters, trailing text, comments, byte order mark (J2, Q1) |
| nesting | generator | 40 | arrays and operators at 254, 255, 256 and deeper levels (J2, Q2) |
| operators | generator | 200 | objects with zero, one and two members, duplicate names, every operator, names in other case or escaped (J2) |
| counts | generator | 200 | each operator at counts 0 to 4 and as a member that is no array (J2) |
| numbers | generator | 300 | decimals near and past the double's precision, exponents near the scale's limits, zeros with exponents, integers near 2^53 (J2, Q3) |
| facts | generator | 300 | missing, extra and refused facts, numbers that do or do not terminate, round-trip or reach 2^53, `-0` (J3) |
| places | decision | 200 | at least 10 lines for each of Q4 to Q20, with characters beyond U+FFFF and lone surrogates in `substr`, `cat`, `in` and the result, and input names with a `.` and the empty name |
| operations | java | 1,500 | each operator at least 30 times, on literals, facts and nested operations drawn from pools of texts that Java reads as numbers (Q7), negative zero, `NaN` and infinities made by division, lists, `null`; each with a result type that accepts it and one that refuses it (J4, J5) |
| compositions | java | 800 | random documents of nested operators on two to four facts (J4, J5) |
| repeats | java | 50 | a document and facts of an earlier line, run twice by one provider (J6) |

The generator bounds its own documents: lists of at most 8 literal items, operators nested at most 6 deep, `map`, `filter`, `reduce`, `all`, `some` and `none` nested at most 2 deep, and texts of at most 40 code units, so no drawn line can do much work. The generator checks its counts before it writes.
The freeze also states that Node's port in `node/rules/src/jsonlogic/` was begun on 2026-12-24 during the review of version 1, from Java's sources, and that the generator was written without reading it.
The freeze records the file's SHA-256 and that of each generator file and of the writer, the writer's commit, Python's version, the JDK's version, and the SHA-256 of the jars of Gson 2.14.0 and json-logic-java 1.1.0, since `Double.toString` and `Double.parseDouble` define parts of these laws and `Double.toString` changed in JDK 19.

## 5. The measure and the stop

- **Measure.** The count of lines on which Node's answer differs from the written answer: a value as canonical text, a refusal by its stage. Each line is timed, in Node and in Java's test, and a line slower than 2 seconds counts as a difference.
- **Stop.** A run with a difference is a finding. It is recorded as an amendment with its cause, and the fix is judged by the same lines. A line is never removed or changed to make a run pass; a wrong answer of Java's is an amendment that names the line and Java's fix.
- **H2 fails** when the writer stops on a `generator` or a `decision` line; this is settled before the freeze, by a fix of Java or of the generator, recorded here.
- A line that takes Java longer than 2 seconds is a defect of the generator, which section 4 bounds, and is fixed before the freeze.

## 6. What this does not claim

- It does not claim that json-logic-java 1.1.0 follows the JsonLogic specification, nor that Node answers as json-logic-js does.
- It covers only the drawn lines; an operator's behaviour that no line reaches is a claim of the port's code, not of this test.
- It does not judge how a rule document names a provider, nor how a rule reads its result; that is the binding of S1.
- It does not bound the work of a document. A small document can do exponential work, such as `map` nested over lists of two items; a document is written by the rule's author, so its cost is the author's. A fact is a scalar and makes no list longer, but a text fact makes work grow with its length, in `in` with the product of two lengths.
- The types of a line carry no `choices`, bounds or lengths, which `Kernel.Type` holds and the provider accepts. Their checks are those of a rule's types, which LAWS.md and the shared cases judge; this file does not.
- For the groups whose oracle is `java`, Java is the only judge: a defect that Java and the port share is not found there.

## Amendments

### Amendment 1: the freeze (2026-12-24)

- **Why.** The re-check of version 2 judged this file ready to freeze once N1 was fixed and the person had decided the places of section 3.2; version 3 fixed N1 and the re-check's T1 to T3.
- **The person's decision is provisional.** stibe was asked on 2026-12-24 whether Q1 to Q20 hold as Java does, with Q4 aligned. He was away and had asked that started work be finished without him. So the recommended answer, "as Java, with every library failure refused alike", is taken provisionally. If he decides otherwise, an amendment changes the statements and their lines.
- **Changes since version 3, before the freeze.** Q4 now states which `substr` fails: an index past the end, or, with a length, an index still before the start. Its old words "past either end" were wrong for two arguments, where a negative index before the start answers the empty text. docs/rules.md says the same.
- **Stops of the writer before the freeze.** `WriteJsonLogicAnswers` stopped on 17 lines; each was fixed before the freeze, and no line was judged by Node before it.
  - **G1, a finding about Java.** Java's provider loaded a document that starts with a byte order mark, since Gson's reader skips one; section 3.1 refuses it. Java's provider now refuses it at `compile` (2 lines of the group grammar).
  - Java's harness did not read a fact written as `{"$number": …}`, so 13 lines of the group facts were refused for the wrong reason. `JsonLogicLines` now reads such a fact as the rational it writes, as Node's harness does.
  - Two lines of the generator were wrong. `{"substr":["abc",-4]}` answers the empty text, as above, and was replaced by `{"substr":["abc",-5,4]}`. In `{"*":[1e200,1e200]}` the literal is no double's decimal, so it was refused at `compile`; it was replaced by `{"*":["1e200","1e200"]}`, whose texts Java reads as numbers (Q7).
- **How the generator states a class.** In the groups grammar, operators and counts, every document is an array at the top. A run of a loaded one answers a list or fails, and J5 and J4 refuse both at `evaluate`. So the generator needs no model of the library there, and its class names only whether the document loads.
- **Independence.** The generator was written by the author of Node's port, from this file, without opening the port's files. After the stop on the line of `substr`, the library's source of `substr` was read to state Q4 exactly. Node's port in `node/rules/src/jsonlogic/` was begun on 2026-12-24 during the review of version 1, from Java's sources.
- **The run that follows.** Node is judged by section 5 on the frozen file. Java's test `JsonLogicCasesTest` reads the same file and times each line too.
- **Frozen files**, SHA-256:
  - `jsonlogic.jsonl` (4,110 lines, with Java's answers): `947a698c52166dbd79fa8aca21f46f278b0287fe8e884b04185f5e90bec32d3e`; the generator alone writes `cf3fa0dfce895929e401ab9defbbd3ee4c3b1ddaa9bc684f117b4b100abddcdf`, and the writer then the frozen file, byte for byte.
  - `generator/jsonlogic.py` `2091f14c7a2d9db62e9cd78a0d6d06dc75b213374c771b6e1d2cfba11ba626c2`, `jsonlogic_draws.py` `450f539a8dd6a3eb20fe72ecc87da253a2e5303b3f9847cbefb4b4223acc939d`, `jsonlogic_grammar.py` `b70be8a539dc262569e317907e3e7951ea720e74bfb9ba816f96555639e0648b`, `jsonlogic_java.py` `8458a24c576f5c6e620f46d29abf2b72fdaac744b44b648b44f551df8948e294`, `jsonlogic_lines.py` `c6058842375213f9db5c59b89f9e22093669d28709dd9e27e2cf965645158d50`, `jsonlogic_loads.py` `f17631d8adbcad6fa0274d8982cfb6027415bc87b0761361228a58b020d38568`, `jsonlogic_numbers.py` `7f4d14000f57afb375ee0f54790e980d90dfd009dc8a7387a4241b0a56097c05`, `jsonlogic_places.py` `9b57aa21a25d33e04c9136a4b1762d4e3583cabb74a407452a1934fb3ca9fcb6`, `jsonlogic_places_more.py` `fdc468ba3a768d4024affb885efc9888739032c3233b60fd8a35cc16318a1a14`, `jsonlogic_values.py` `1785ba362d84c8f37ae06e25a07c4de876c01e36043826ab15b74d3d0ae8523e`.
  - The writer `WriteJsonLogicAnswers.java` `2e7928b9779c783ac6f2ff59afaeddeb8bccf7d534d0f84212891b619ea99a8b` and its reading `JsonLogicLines.java` `3a45795fb09136153107ed53430eb1f9466b7107f9e2570a7edc526f45be052f`, as commit `e36325a` holds them.
  - Python 3.13.18; OpenJDK 21.0.13.1; `gson-2.14.0.jar` `2cbd119bf1961c28788310963dc80ba65f58cdeec1dd139c8bdb1240faa2c36f`; `json-logic-java-1.1.0.jar` `2c40eb5a07c0070d972fec77a8bf4c37cd181eb06e7e59a7ba28df0e78bee0fa`.

### Amendment 2: the run (2026-12-24)

- **Node, first run on the frozen file.** 5 differences, all faults of Node's port, recorded as finding F7:
  - `{"===":[[0],[-0]]}` and `{"!==":[[0],[-0]]}` (j1582, j1584): the port's Java equality tested JavaScript's identity before numbers, and that holds `0` and `-0` equal, where `Double.equals` does not.
  - Composition 7 (j3288 to j3290): the port's `===` held two nulls unequal, where Java's `left == right` holds them equal, so `{"!==":[null,null]}` was true and chose the wrong branch.
- **The fix.** `isJavaEqual` compares two numbers first, and `===` decides every pair by it. No line was changed.
- **Node, second run.** 0 differences on 4,110 lines; no line took longer than 2 seconds.
- **Java.** `JsonLogicCasesTest` answers every line as the writer wrote it, each within 2 seconds. Both Java paths call the same provider, so this one test judges both.
- **H1, H2 and H3 hold on these lines.** H2 held from the writer's last run before the freeze, after G1.

### Amendment 3: the findings of the code review (2026-12-24)

- **Why.** An independent code review of the port compared Node and Java on rows of its own, in both builds. It found three defects of the port that the frozen lines do not reach, and smaller points. The frozen lines and their hashes above are unchanged.
- **F8, the library's `ArrayLike`.** An operation whose one argument is a list receives that list spread as the library's `ArrayLike`, and `missing` on data that is no mapping answers it as it is. Its `equals` answers false for every list but itself, and its hash is its identity. Node compared it by its items, so `===`, `!==`, `in` and `missing` answered otherwise. Node now marks the spread list and follows Java's `equals` and `hashCode` for it.
- **F9, time.** Two pieces of Node took quadratic time where Java takes linear time. One was the pattern of `Double.parseDouble` on a text of many digits, which a fact can hold. The other was `missing`, which compared every option with every kept one. A text of 100,000 digits took 16 seconds, and `missing` over 2^16 names took 23 seconds. The pattern now has one way to match a text, and `missing` keeps its options in a hash set, keyed as Java's `equals` and `hashCode` class them. The trailing zeros of a safe number are counted by a loop, for the same reason.
- **The cases.** `generator/jsonlogic_findings.py` writes `jsonlogic-findings.jsonl`, 12 lines: 7 on the `ArrayLike`, 1 on `missing` over 2^15 names, and 4 on long numbers. Java's provider answers them through `WriteJsonLogicAnswers`. The lines are timed as section 5 states. Both builds answer them as written, and Java's `JsonLogicCasesTest` and Node's test read the file. Its sha256 is d4fa36b3746b2aeb37f1f5ce4bcff358c49381c9155fcf617696055ce6b45eed.
- **The harnesses.** `WriteJsonLogicAnswers` no longer appends a second answer on a second run. It keeps an answered line as it is and stops when Java's answer differs from it. Both harnesses refuse a fact `{"$number": …}` that holds more than one `/`.
- **Limits, stated and not fixed.** These do not answer alike, and no line holds them:
  - A list nested about 3,000 levels deep, built by `reduce`: Java's default stack answers it, and Node refuses it at `evaluate`. At 6,000 levels both refuse.
  - The library evaluates the default of a `var` with a null key twice, so 22 nested such defaults take Java 9 seconds and Node 1 millisecond.
  - A run that doubles a text 34 times ends in an `OutOfMemoryError` in Java, which the provider does not catch.

  A bound on the depth and the size of values would make these answer alike. It is a change of the library's behaviour, and it is left for a decision of its own.

### Amendment 4: the person's decision (2026-12-24)

- stibe chose "as Java, with every library failure refused alike" on the card at 21:59 Zurich time. Q1 to Q20 hold as frozen; no statement and no line changes.
