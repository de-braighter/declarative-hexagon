# Review 1 of BOUNDS.md, blind

Reviewer: an independent agent, on 2026-12-24, at commit 4713ef3. No build ran a case of `bounds.jsonl`.
I read BOUNDS.md, LAWS.md, docs/rules.md, the seven `bounds*.py` modules and `bounds.jsonl`. I read the builds' parsers only to judge whether the bounds can be built.

## What I checked

- **Reproducible.** `python3 bounds.py`, run from a copy of the generator under Python 3.13.18, wrote a file equal byte for byte to `bounds.jsonl`. Its sha256 is `61a0ee3b487b911a37dc5267fbde70363e9c6e8115a866ee203c39ebb1392679`. It holds 290 cases: W1 120, W2 118 and W3 52. Of these, 152 are values, 75 are `evaluate` and 63 are `compile`.
- **Frozen modules unchanged.** `exact.py` and `case.py` have the sha256 that amendment 1 of LAWS.md records.
- **Oracle.** I wrote a second checker in a scratch folder, sharing no code with the generator. It has its own recursive-descent parser of the grammar of docs/rules.md, a depth count by the table of §3.2, and an evaluator of its own (W1 after each operation, lazy branches, one lazy evaluation per template call). It reads each document with PyYAML's BaseLoader. It agreed with every expected answer, all 286 rows it could run. The other four are the rows of 100,000 levels and the 10,000 parentheses, which my unbounded parser could not reach. So every printed text parses back to a tree of the intended value and depth. That covers the exponent sign `10 ** - 303`, the chains of conditionals and powers, the comparison of a sum, and the 25 drawn mixes at 200 and 201.
- **YAML subset.** Every document has no raw tab, no carriage return and no `\/`. Every scalar stands on one line, and every flow collection inside a block collection stands on one line.
- **Premise of H2.** Using the table of §3.2 with parentheses counted, I found depth 12 at most in the shared files and 10 at most in `example/`. That supports H2.

## Findings

### Must

- **M1. A template call whose body does not read `x` hides the depth of its argument.** Place: §3.2, the table row for a template call, and the bullet on early refusal.
  By the table, `t(e)` with the body `1` has depth 2, whatever the depth of `e`. But the compiler still parses `e`, as Java's `ExpressionParser` does before it reads the body. A build that refuses early by its nesting, as the bullet allows, will refuse `t(((...1...)))` with 250 levels. A build that counts by the table will admit it. The claim "each level adds at least one to the depth of the whole text" does not hold for such an argument. No case reaches this form.
  Fix: define `d(t(e)) = 1 + max(d(e), d(body))`, where each `x` of the body has depth d(e). Add cases with the body `1` and with the body `0 if true else x`: an argument of depth 199 gives a value, one of depth 200 is `compile`, and one of 100,000 levels is `compile` without a crash.
- **M2. The YAML nesting bound is promised but not stated.** Places: §4 W2, the last item of "Texts of ...", and §3. docs/rules.md states no such bound either.
  SnakeYAML 2.7, which Java uses, refuses collections nested beyond 50 levels by default. `RuleYaml.read` does not change `LoaderOptions.nestingDepthLimit`. Node's `yaml` 2.9.1 has no such limit. So a valid document nested 51 to 10,000 levels gives `compile` in Java and may give a value in Node.
  The generated case does not catch this. It nests 10,000 levels under an extra key `q` that is no rule, so any build refuses it for another reason.
  Fix: state the bound in the YAML subset of docs/rules.md and in §3, such as "at most 50 nested collections, as SnakeYAML counts them". Then generate a document that would be valid but for its nesting, such as a result record of records if the language admits one, or a nested flow seed. Generate it at 50 (a value) and at 51 (`compile`), and keep the 10,000-level case in that valid place.
- **M3. Some invalid cases lack the control that §4 requires.** Places: `bounds_digits.power_edges` and `drawn_powers`. §4 says "Each invalid case has such a control".
  For the bases 10^20, 10^25, 10^100 and 10^625, the products divisor × count equal 10,000. So both `count` and `count + 1` exceed the bound, for both signs. That makes 16 invalid cases with no value beside them: rows b0052–b0055, b0058–b0061, b0064–b0067 and b0070–b0073.
  The invalid drawn powers have no control either. LAWS.md §4 exempts such cases explicitly; BOUNDS.md does not.
  Fix: for those bases, use `n = 9999 // divisor` for the value and `n + 1` for the invalid case. Add a rule to `counts_of` that every crafted invalid case has a control. Also state in §4 that a drawn invalid case needs no control, as LAWS.md does.

### Should

- **S1. Some W1 promises of §4 are impossible or are not generated.** Place: §4 W1 and `bounds_digits.py`.
  - "Bases of 1, 2 and 1,000 digits ... results on both sides of the bound": with |n| ≤ 600, a base needs at least 17 digits to reach 10,000 digits, since 99^600 has 1,198 digits. No base has 1,000 digits: the drawn bases reach 997 and the literals 910.
  - "Exponents from -600 to 600": the largest |n| is 501.
  - "Sums with coprime denominators of exactly 10,000 and 10,001 digits": rows b0015 and b0016 have denominators of 9,995 and 10,994 digits.
  - The folds use `acc * 10`, not `acc * 2`.
  - The drawn powers are labelled "an exponent near the bound", but their results lie 8,127 to 12,022 digits away from it.

  Fix: correct the text to bases of 17 to 1,000 digits, and add one 1,000-digit base with an exponent at the edge. To reach 10,000 and 10,001 digits exactly, use `1/(a ** 5 * 10^k) + 1/b ** 5`. For the drawn powers, pick the edge exponent from the exact digit count.
- **S2. Lowest terms and the work inside an operation are under-tested.** Place: §3.1 and W1.
  No case has an unreduced intermediate past the bound whose reduced result fits. One example is `1/(10^9999) + 1/(10^9999)`, whose cross product has 20,000 digits. A product that cancels is another.
  No case compares fractions whose cross products exceed the bound. A build that compares by a bounded subtraction would refuse such a comparison wrongly.
  Row b0018, round to 1 place, already catches a build that scales through its bounded multiply.
  Fix: state that the work inside an operation (cross products, the scaling of `round`, the squares of a power) counts for nothing; only its reduced result counts. Add the two cases above.
- **S3. Some W2 forms that §4 lists are missing.** Place: §4 W2 and `bounds_depth.py`.
  - Only `+` has a nested chain; `-`, `*`, `/`, `and`, `or` and `**` with parentheses have none.
  - Of the comparisons, only `<` is tested.
  - There is no field chain at the bound; the field cases have depth 2 leaves only.
  - There are no 100,000 levels of parentheses.
  - The exponent sign (`1 ** - - ... 1`) has no case at 200 and 201, though it is a form a parser may count apart.
  - `has`, `isNull` and `append` are in the table but have no case.

  Fix: generate the missing forms. Test `has(acc.a)` if the language admits it without OpenAPI. Otherwise state in §6 that the depth of `has`, `isNull` and `append` is not judged.
- **S4. W3 has too few written-out pairs.** Place: §4 W3 and `bounds_templates.py`.
  Only nesting of at most 5 levels has written-out pairs. The laziness cases and the fold cases have none, though they give values. "Where the depth allows" is wrong: a written-out form of 10 levels of `x + x` has depth 31, and it is the size (3^n copies) that limits it.
  The oracle also evaluates the tree rather than "computing from the construction", as §4 says.
  Fix: pair each value case where the written text stays under, say, 100,000 code points, and say so. Add a self-check in the generator: n nested calls of `x + x` give a · 2^n, and of `x + x + x` give a · 3^n.
- **S5. The time limit is not defined well enough to measure.** Place: §2 H1 and §5.
  It is not stated what the 2 seconds cover on each path: reading the document, compiling it, writing and running javac for the class of `RuleSource`, and the run itself. Nor is it stated whether the start of the process or the JVM is excluded.
  A build without W3 would evaluate b0247 2^99 times. "Every case runs" then needs a watchdog that ends the case, and an isolation that survives running out of memory.
  Fix: state what is timed, and say that the harness ends a case after a fixed limit, such as 10 seconds, and counts it as a difference.
- **S6. H2 is not measured as stated.** Place: §2 and §5.
  The examples "compile and run as before", but no measure for them is named, such as `mvn -f java/pom.xml verify` and the Node suite passing.
  The premise of H2 counts depth without parentheses, using tooling outside the repository.
  Fix: name the commands. Restate the premise by the table of §3.2, such as "12 at most in the shared files and 10 in `example/`, as this review counted it", or measure it in the freeze.
- **S7. §4 names a file that does not exist.** Place: §4, first line. It names `generator/bounds_cases.py`.
  Fix: list the real modules: `bounds_tree.py`, `bounds_value.py`, `bounds_row.py`, `bounds_digits.py`, `bounds_depth.py` and `bounds_templates.py`. The freeze must record their hashes.

### Nit

- §3.2 says "a template counts with its body written out". A reader may take that as text substituted with parentheses, which adds levels. Write "as the table counts it".
- §3.1: say that a number past the bound is `evaluate` "also when every operand is a literal", as L4 does. All cases of `power_edges` are literal only, so a build that folds constants at compile would fail them, rightly.
- `bounds_depth.py` checks with `assert`, which `python3 -O` skips; use `require`, as `bounds.py` does. `bounds_tree.py` imports names it does not use.
- The freeze should record Python 3.13.18, since `random` does not promise the same draws across versions.
- Row b0013, labelled "control: the branch taken", is the invalid one, and its control is b0012. Row b0289 in W3 has its control in W1 (b0116). Name the pairs plainly.
- Only `false and E` tests a skipped W1 operand. Add `true or E`, and `true and E` as the evaluated control.
- Add an uncalled template of 100,000 levels that gives a value. It catches a build that parses every template eagerly.
- The working tree of this checkout holds uncommitted Node files that implement the bounds: `depth.ts`, `arithmetic.ts`, `primary.ts` and a changed `rational.ts`. The freeze amendment should state that no build has run `bounds.jsonl`.

## Verdict

The bounds answer the question, and the oracle is right on every case I could re-derive. M1 and M2 leave inputs on which two correct builds may disagree. M3 breaks a rule that §4 states.

The file may be frozen once M1 to M3 are fixed and `bounds.jsonl` is regenerated. The new rows need only a short re-check, not a second full review. I recommend fixing S1 to S7 before the freeze too, since most are corrections of the text, and after the freeze each would cost an amendment.

## Re-check

On 2026-12-24 I re-checked commit 4e7076b under the same rules: blind, and no build ran `bounds.jsonl`.

### What I checked

- **Reproducible.** `python3 bounds.py`, run from a copy of the generator under Python 3.13.18, wrote a file equal byte for byte to `bounds.jsonl`. Its sha256 is `4f09ad6f2259deeec250ee905c8c5ae9b67518ae1da5acdb27f27a345e4a8c45`. It holds 352 cases: W1 138, W2 151 and W3 63. Of these, 192 are values, 79 are `evaluate` and 81 are `compile`.
- **Frozen modules unchanged.** `exact.py` and `case.py` still match amendment 1 of LAWS.md.
- **Oracle.** I gave my independent checker the new depth of a template call, `has` and `isNull`, flat records, and a nesting bound of 50. It then agreed with all 345 rows it could run. The other seven are the texts of 10,000 and 100,000 levels, which my unbounded parser cannot reach, and the document nested 10,000 levels. All seven expect `compile`.
- **YAML subset.** Every document is still inside the subset of docs/rules.md.

### The findings

- **M1 is fixed.** The table now says `1 + max(d(e), d(body))`. The generator's `depth_of` and the rows b0217, b0223 and b0224 match it: a body that ignores `x` gives a value at 200, and is `compile` at 201 and at 100,000 levels.
- **M2 is fixed in substance.** §3.3 states the bound, and it is the default of SnakeYAML 2.7 that Java's `RuleYaml.read` keeps. I know of no valid place in a rule document that nests near 50.
  - The claim of §3.3 is short by one. By SnakeYAML's count, a derived fold with a record seed nests 6 levels: the root, the rule, `derive`, its item, the fold and the seed. Write "about 6", or "fewer than 10".
  - Rows b0236 and b0237, at 50 and 51, both give `compile` for a reason other than the bound: records are flat. So the pair tests that no build crashes, not where the bound lies. §4 now says so, and that is acceptable.
- **M3 is fixed.** Every crafted invalid power now has a value beside it, from `9999 // k`. Drawn and huge cases are stated as having no control.
- **S1, S2, S3, S5, S7 and the nits are taken in.** I checked by hand that b0017 to b0020 and b0134 to b0137 sit exactly where their labels say.

### What is left (should, not blocking)

- **S6 is half done.** §2 still says "7 levels, ... parentheses not counted". Replace it with the count by the table: 12 at most in the shared files and 10 in `example/`.
- **S4 is half done.** §4 still says the oracle computes "from the construction". The generator still evaluates the tree, and has no self-check that nested `x + x` gives a · 2^n. The written-out pairs and my checker cover this. Either add the check, or write "evaluates the tree it builds".
- **Node's time limit and §5's "Every case runs" now contradict each other.** A Node case that hangs ends the whole run by the time limit of the CI job, so the later cases never run. Run each case in a worker thread that can be ended, or say plainly that a hang ends the run, and that the run is repeated after the fix.
- **The scope of §3.3 is unclear.** Java reads OpenAPI documents with the same `RuleYaml.read`, so the bound of 50 holds for them too. A valid OpenAPI schema can nest past 50. Say that §3.3 judges rule documents only, and name the OpenAPI documents in §6 until Node reads them.

### Freeze verdict

The must findings are fixed, and the oracle agrees with an independent checker on every row it can run. The pre-registration may be frozen: record the sha256 above, the seven `bounds*.py` modules and Python 3.13.18 in its first amendment. The four points left are best fixed in the same commit as the freeze, since they change text and no case.
