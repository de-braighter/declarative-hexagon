# Review 1 of the laws of the JsonLogic provider, blind

An independent reviewer judged JSONLOGIC.md version 1 on 2026-12-24, before any build had run a line of `jsonlogic.jsonl`. The reviewer wrote neither plan nor generator, read no Node code, and edited no file but this one. It read the Java provider, `Kernel`, docs/rules.md and the library's sources, and ran probes on OpenJDK 21.0.13 with Gson 2.14.0.

## Verdict

**Revise.** Sections 3 and 3.1 are true of Java, and every example in them holds in a probe. But Q4 describes a Java fix that does not exist, §3.2 misses eleven surprising places, and the `class` oracle cannot judge the groups that matter most.

## What was checked and holds

- J1 (JsonLogicProvider.java:81-85); J6 (`log` absent at :26-30; the library caches the parse).
- §3.1 operators and counts: these match `validateValue` and `checkArguments` (:120-169). Every non-array value counts as 1, and a second member is refused at :130.
- §3.1 grammar: a BOM, `\'` and `\x` are refused; a raw U+0001 in a text is accepted, since a text goes through `skipValue` (:151).
- Q2: 255 nested arrays or `{"!":` levels load; 256 are refused.
- Numbers: `0e2147483648` and `9007199254740991` load; `0e2147483649` (NumberFormatException), `9007199254740992` and `1e±2147483647` are refused, each in under 1 ms.
- J3 (Kernel.java:393-405); J5 (`{"*":[1e15,10]}` is refused at evaluate).

## Must fix

**M1. Q4 states a Java fix that is not in the code.** `run` catches only `JsonLogicException | ArithmeticException` (JsonLogicProvider.java:76). Probes show what still passes uncaught:
- `{"cat":[null]}` and `{"cat":{"var":"s.x"}}` throw NullPointerException.
- `{"substr":["ab",5]}` and `{"substr":["abc",-9,1]}` throw StringIndexOutOfBoundsException.
- `{"*":[[],1]}` throws IndexOutOfBoundsException, which Q4 does not name.

Java must catch every RuntimeException of `engine.apply`, with a test, before `WriteJsonLogicAnswers` (not yet written) runs. Q4 must name all three, and the writer must stop on an uncaught exception.

**M2. Section 3.2 misses these places.** For each, a person must decide, docs/rules.md must state it, and §4 must hold lines (S3). All were seen in a probe or read in the source.
- **Q10. Spread.** When a pre-evaluated operator gets exactly one argument and that argument is a list, the list becomes its arguments (PreEvaluatedArgumentsExpression). `{"!":[[0]]}` is true and `{"+":[[1,2]]}` is 3.
- **Q11. Arithmetic arity.** `-`, `/` and `%` read only their first two arguments, so `{"-":[10,1,1]}` is 9. A unary `-` negates and a unary `/` answers `null`. `+`, `min` and `max` with no argument answer `null`. `+` and `*` unwrap a list to its first element, and an empty list throws. A Boolean, `null` or a list in any other arithmetic answers `null`.
- **Q12. Comparison.** With 3 arguments all four operators compare "between", `>` and `>=` too. A fourth argument is ignored: `{"<":[1,2,3,0]}` is true. Two texts compare as numbers, so `"10"<"9"` is false. `null` and a Boolean make the comparison false. Fewer than 2 arguments load and then fail at evaluate.
- **Q13. Truthiness.** An empty list is falsy, `NaN` is falsy, and a mapping is always truthy. `and` and `or` answer the operand that decides, not a Boolean.
- **Q14. Equality beyond Q5.** A text against a Boolean compares truthiness: `"false"==true` is true and `"0"==false` is false. Any other two non-null values are equal when both are falsy: `[]==0` is true and `[1]==1` is false. `===` compares lists by `List.equals` with `Double.equals`: `[1,2]===[1,2]` is true and `[0]===[-0]` is false.
- **Q15. `var`.** A default is evaluated without data, so `{"var":["q",{"var":"x"}]}` answers `null`. A fact of `null` answers the default. A number key is truncated by `intValue` (1.9 reads index 1). Against the mapping of facts a number key answers the default. `""`, `null` and `[]` answer the whole mapping. An input whose name holds `.` cannot be read. A non-index part on a list is a refusal.
- **Q16. A mapping as text.** `{"cat":{"var":""}}` writes `{x=0.0, y=null, s= 0x1p3 , …}`: Java's `AbstractMap.toString`, in input order. Inside `reduce` it is a `HashMap`: `{current=2.0, accumulator={…}}`.
- **Q17. An operand that is no list.** `map` answers `[]`. `reduce` answers its initial value. `all` of `null` or of `[]` is false. `some` and `none` of `null` are false and true. `filter`, `all`, `some` and `none` refuse any other scalar.
- **Q18. `substr`.** It counts UTF-16 units, so an astral character splits into a lone surrogate. `Kernel` counts code points for `minLength`. An index must be a number, so `"1"` is refused, and it is truncated toward zero.
- **Q19. `missing`.** A number key is never present and is reported as a number. Inside `map` it answers its arguments. The first argument of `missing_some` must be a number.
- **Q20. Negative zero.** A literal `-0` is −0.0, because the library reads the text itself. A fact `-0` binds as +0, because `Rational` has no −0. With fact `x=-0`, `{"==":[{"var":"x"},-0]}` is false. A result of −0 answers 0.

**M3. J3 must state the fact format.** J3 must say that a fact `-0` binds as +0 (Q20), since Node's `JSON.parse` keeps −0. It must also say how `1/3` is written in a line, since JSON cannot write it. "A number fact keeps its text" does not say.

**M4. The `class` oracle is not independent where it matters.** §4 says the generator judges `class` "by sections 3 and 3.1". But J4 makes the library the definition, so no `value` or `evaluate` class of `operations` or `compositions` follows from this file. The plan must name, per group, the lines that carry a class, with a least count of them.
For Q4 to Q20, the generator should write the expected answer that the person's decision in docs/rules.md states, not a class alone. Otherwise Java is the only oracle there, and a Java defect such as M1 would be written as truth.

**M5. The freeze must pin the JDK and the jars.** J3, J5, §3.1, Q6 and Q7 are defined by `Double.toString` and `Double.parseDouble`. `Double.toString` changed output in JDK 19 (JDK-4511638). The freeze must record the JDK (21.0.13 here) and the SHA-256 of the Gson 2.14.0 and json-logic-java 1.1.0 jars, beside Python's version.

## Should fix

**S1. §6 overstates.** The work of a document can grow exponentially: `map` nested over two-element literal lists does about 2^80 steps within 255 levels. The work also grows with a fact: a text fact of length n costs n per `cat` and `parseDouble`, and n·m in `in`. The sentence should read: "a fact makes work grow only in proportion to the length of its text". The generator must bound lists and depth, and §5 must call a Java line slower than 2 s a generator defect.

**S2. Q7 must be exact.** Java's `trim` strips every character up to U+0020, not Unicode white space. `+NaN` and `-Infinity` are read, a hexadecimal number needs `p`, and `1.` and `.5` are read. For `==`, a text that is empty after trimming is 0. 

**S3. Groups and counts.** The `operations` group needs at least 10 lines for each of Q4 to Q20. It needs lines with astral characters and lone surrogates in `substr`, `cat`, `in` and the result, since canonical text escapes each unit (LAWS F3). It needs input names with `.` and the empty name.

**S4. Contracts with bounds.** `Kernel.Type` carries `choices`, bounds and lengths (Kernel.java:132-136), which the provider accepts; the line's types have none. Add them, or a non-claim to §6.

**S5. J5's form.** J5 should name LAWS §1's canonical form: `{"+":[0.1,0.2]}` answers `{"$number":"7500000000000001/25000000000000000"}`.

## Re-check of version 2

The same reviewer judged version 2 blind on 2026-12-24, with the fixed `JsonLogicProvider` (the diff of `run` and its test) and probes on the rebuilt core jar. It read no Node code.

### Verdict

**Freeze after the person's decision, once N1 is fixed.** Version 2 meets M1 to M5 and S1 to S5. Every example of Q4 to Q20 holds in a probe except the two places of N1. docs/rules.md does not yet state Q1 to Q20, which §3.2 requires before the freeze.

### The earlier items

- **M1, met.** `run` now catches `JsonLogicException | RuntimeException | StackOverflowError`. Each of these is now refused at evaluate: `{"cat":[null]}`, `{"substr":["ab",5]}`, `{"*":[[],1]}`, `{"+":[[[]]]}`, and `===` and `in` on a `reduce` mapping that holds itself. A list or mapping result is refused before `Kernel.value`.
- **M2, met** by Q10 to Q20, apart from N1. These hold in probes:
  - `{"-":[10,1,"z"]}` answers `null`, as "every argument must be readable" says.
  - `{"cat":{"reduce":[[1,2],{"var":""},0]}}` writes `{current=2.0, accumulator=(this Map)}`.
  - The mapping of facts writes `{x=0.0, y=null, a.b=1.0, =e}`, and `{"var":"a.b"}` answers `null`.
  - `{"cat":[{"var":"x"},{"==":[{"var":"x"},-0]}]}` with the fact `x` = `-0` writes `0false`.
  - Q7: `" \u0001 5\u001f"`, `"+.5f"`, `"0x1p3d"`, `"0x1.8P1F"` and `"1."` are read as numbers. `"\u00a0"` is not trimmed, so it does not equal 0.
- **M3, M4 and M5, met** by J3, the `oracle` column with the writer's stop, and the freeze record.
- **S1 to S5, met** by §6, the bounds of §4, the last item of §5, Q7, the group `places`, the non-claim on bounds, and J5.

### Must fix

**N1. Q18 and Q19 are not true as stated, and `decision` lines would carry their error.**
- *Q18.* "Each is cut toward zero" is false outside the range of `int`. Java narrows by `(int)`: `NaN` becomes 0, and a value beyond the range becomes `Integer.MIN_VALUE` or `Integer.MAX_VALUE`. Then start plus length wraps in 32 bits.
  - `{"substr":["abcdef",{"/":[0,0]}]}` answers `abcdef`.
  - `{"substr":["abcdef",-1e10]}` answers the empty text.
  - `{"substr":["abcdef",1,2147483647]}` answers the empty text, not `bcdef`.

  Q15's number key uses the same `intValue`, so it must say the same.
- *Q19.* On data that is no mapping, `missing_some` answers its list only when its first argument, as an `int`, is above 0. Otherwise it answers `[]`. In probes, `{"missing_some":[0,["a"]]}` inside `map` answers `[]`, and with `1` it answers `["a"]`.

The group `places` needs lines at each of these edges.

### Should fix

- **T1.** Q6's example `[1.0, a, null]` arises in `cat` only beside another argument, `{"cat":[[1,"a",null],""]}`. A single list spreads by Q10, and its `null` then fails. Q6 should give that example and point to Q10.
- **T2.** Q10 lists `==`, `!=`, `===` and `!==` among the operators that spread. Their exact count of 2 (§3.1) means they never meet one list, so a line can never show it. Q10 should say so, so that no `decision` line expects it.
- **T3.** The worktree already holds an untracked `node/rules/src/jsonlogic/`, though §1 of version 1 said the port follows the plan. The freeze record should state when the port began. It should also state that the generator was written without reading the port.
