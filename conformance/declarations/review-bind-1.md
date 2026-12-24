# Blind review of the bind cases (b001-b095)

Read: `Rules.java` (compile, bind, source, providerInputType, output, satisfies, bound, checkCreateOutputs), `RuleBinding.java` (constructor, check, apply, scalar), `rules/RuleOutput.java`, `rules/RuleTypes.java` (outputType, shape), `rules/JsonLogicProvider.java` (constructor, validateDocument), `Kernel.bind` and `Type.validate`, `VersionedRules.selector`, the call site in `Declarations.resource`, and `schema/weave.schema.json` for what the schema refuses before bind. node/ was not read.

The model of an answer shows, per binding, the rule, the input *descriptions*, `allow`, the output *paths* and `usesStored`. It never shows a source's type contract. So a positive case (OK) can tell two implementations apart only through those fields, or through an example that runs the binding. Several proposals below add an example for that reason.

## 1. Branches of the bind path

R = reached (case), N = not reached. Messages are shown after the prefix `<path>: rule binding '<name>': `.

### Rules.compile
| Branch | Status |
|---|---|
| compositions require a rule library | R b093 (REFUSED) |
| pins require a rule library | **N** |
| rules file missing / does not compile | R b094, b095 |

### Rules.bind (outer)
| Branch | Status |
|---|---|
| hook '<x>' needs a rule binding (rule) | R b002 |
| same, composition | R b003 |
| hook naming neither a rule nor a composition passes | R b030/b062 (`reader`) |
| hook check runs before every binding check (whole loop throws first) | **N** |
| rule binding has no hook | R b004 |
| does not fit <point> (non-usecase point) | R b005 |
| same, binding on a usecase point AND a driven point | **N** (variant) |
| only the first failing binding is reported (throw ends the forEach) | **N** (b007's first binding fits) |
| stored inputs require the default CRUD and SQL delegates | **N** |
| stored inputs require usecase.beforeUpdate, only beforeCreate | R b029 |
| same, on beforeCreate and beforeUpdate together (allMatch) | **N** |
| stored inputs ... without driven read hooks, driven.beforeRead | R b030 |
| same, driven.afterRead | **N** |
| stored found through a JsonLogic argument (recursive usesStored) refused on beforeCreate | **N** (b047 only the accepted side) |
| managed outputs require the default CRUD and SQL delegates | **N** |
| managed outputs ... driven read hooks, driven.afterRead | R b062 |
| same, driven.beforeRead | **N** |
| same, allowed when the contract has no UPDATE and no action | **N** (needs a create-only contract) |
| example n: prefix, index | R b065, b078 |
| required managed outputs must be initialized on create: [...] | **N** (see b061 below) |

### Rules.bind (one binding)
| Branch | Status |
|---|---|
| expected exactly one rule, composition or selector | **N**, guarded by the weave schema (`oneOf`) |
| unknown rule | R b008 |
| unknown composition | R b009 |
| version selectors require trusted pins | R b011 |
| unknown version selector | R b087 |
| selector must declare a closed string enumeration | R b088 |
| unregistered version / names differ in case alone (VersionedRules.selector) | **N** (needs rules+pins fixtures) |
| archive adds `evidence` to the versioned result | R b091 (and b092 without) |
| composition root = last of order | R b010 |
| `returns` absent: type from finish/body | **N** (every base rule has `returns`) |
| versioned binding requires allow: allowed | R b086; null R b084; "allowed" R b085 |
| default allow `$` when no allow and no store | R b001, b016 |
| no allow when store is set | R b017 |
| a write hook requires a boolean result at '<allow>' | R b012, b015, b016 |
| selectType: expected required result path (missing member) | R b013, b059 |
| selectType: below a scalar | R b014 |
| selectType: unknown result path | unreachable (required is a subset of fields) |
| selectType: expected non-null result path | **N** (needs a rule with a nullable result) |
| invalid result path (RuleOutput.segments) | **N**, guarded by the schema pattern of `allow` and `store` |
| expected inputs [...] missing / extra | R b018, b019 |
| check order: allow before inputs, inputs before store | **N** (no case breaks two things) |

### source (text)
| Branch | Status |
|---|---|
| invalid rule input source | **N**, guarded by the schema pattern |
| unknown context source | R b021 |
| context: kind (`expected number`) | R b022 |
| context: bounds, enumeration, integer, boolean, string (`Kernel.bind`) | **N** (`number above maximum`, `expected one of [A, B]`, `expected integer`, `expected boolean`, `expected string`) |
| context text for an enumeration accepted | R b023 |
| proposed: unknown / readOnly / not required | R b024, b026, b031 |
| proposed: `nullable: true` | **N**: b025 is refused by the kind check instead (see section 3) |
| proposed writeOnly accepted (the readOnly/writeOnly test swaps by side) | **N** |
| stored: writeOnly | R b027 |
| stored readOnly accepted | **N** |
| stored: unknown or not required ("readable" text) | **N** |
| kind INTEGER←integer, NUMBER←integer, BOOLEAN, STRING (enum) | R b001, b033, b035, b039 |
| NUMBER←number accepted | **N** |
| kind refusals | R b025, b032, b034 |
| expected kind OBJECT/ARRAY (switch default false) | **N** (needs a rule with a record input) |
| satisfies: enum missing | R b038 |
| satisfies: enum holds a label outside the rule's choices | **N** (needs a rule narrower than `kind`) |
| satisfies: maximum above | R b036 |
| satisfies: source without any bound where the rule has one | **N** |
| satisfies: exclusiveMinimum/exclusiveMaximum | **N** (needs a contract property) |
| satisfies: minLength/maxLength | **N** (needs a rule with string lengths) |

### source (JsonLogic) and providerInputType
| Branch | Status |
|---|---|
| invalid JsonLogic input source | **N**, guarded by the schema pattern |
| unknown JsonLogic input source, property / context | R b043, b044 |
| context kind string / integer | R b046 / b045 |
| context kind boolean / number | **N** |
| property type not scalar: Expected scalar JsonLogic input | **N** |
| argument then judged by source(): readOnly, not required, nullable | **N** |
| Cannot read JsonLogic document (missing file) | R b041 |
| Cannot read: file not UTF-8 (`Files.readString` throws MalformedInputException, an IOException) | **N** |
| Invalid JsonLogic document (IOException/JsonLogicException wrapped) | R b042 |
| validateDocument messages that pass unwrapped: byte order mark, Unexpected data after, Expected a JsonLogic operator, Unsupported operator, exactly one key, argument count, safe decimal boundary | **N** in bind (the rules conformance may hold the documents; what bind owns is that these are *not* wrapped as "Invalid JsonLogic document") |
| provider's return not checked at bind | R b048 |

### output
| Branch | Status |
|---|---|
| cannot store a rule output in 'id' / state | R b050, b051 |
| storing into a property named `state` when the resource has no state | **N** (accepted) |
| expected a read-only output property (writable, unknown, writeOnly) | R b052, b053, b054 |
| expected a string enumeration | R b055 |
| outputType: expected a non-null scalar output contract (nullable, object, array) | **N** (no such read-only property in base) |
| outputType: unsupported output format / int64 | **N**; int32 R b058 |
| outputType: unsupported schema keyword / unknown type | **N** |
| incompatible result path (kind) | R b056, b060, b083 |
| NUMBER output ← INTEGER result accepted | **N** (no read-only number property) |
| enumeration narrower | R b057 |
| enumeration check skipped when target or source has no choices (label → note) | **N** |

### checkCreateOutputs
| Branch | Status |
|---|---|
| contract without CREATE skips | **N** (needs a contract) |
| create binding gives every required output | R b049, b061 |
| required output missing on create | **N** |

### Examples (RuleBinding.check)
| Branch | Status |
|---|---|
| expected a rejected proposal | R b065, b078 |
| expected an approved proposal with its outputs (rejected, allowed true / outputs given) | R b066, b067 |
| output field set differs | R b072, b073 |
| unexpected example output (value, kind) | R b074, b075; 24.0 equal R b077 |
| raw "Missing or unsupported scalar rule input" (expected output not a scalar) | R b076 |
| could not be evaluated: input missing/kind/fraction/guard/stored missing | R b068-b070, b080, b082 |
| could not be evaluated: output conversion fails (target bounds, int32) | **N** |
| number output exact decimal of a fraction | **N** (needs a read-only number property; b083 never reaches the example) |
| versioned example, identify evidence without recording | R b089, b090 |
| JsonLogic evaluated in an example | R b081 |
| Problem status != 422 / RuleBinding constructor refusals / "Only versioned decisions can be archived" | unreachable from Rules.bind |
| weave `archive` with a non-versioned binding (Rules passes archive=null) | **N** |

## 2. Proposals for branches reachable from a weave file

In the style of `bind_cases.py` (helpers `one`, `weave`, `changed`, `by`, `logic`, `versioned`, `FITTING`, `STORING`). The expected answer is my reading of Java; Java must write it.

### By the binding alone (no new fixture file)
```python
# outer bind
("a hook without a binding and a binding without a hook",
 weave({"check": FITTING}, hooks={"usecase.beforeCreate": "short"})),            # hook 'short' needs ... only
("a binding on a usecase point and a driven point",
 one(FITTING, hooks={"usecase.beforeCreate": "check", "driven.beforeCreate": "check"})),
("two bindings that both fail",
 weave({"first": changed(FITTING, rule="unknown"), "second": changed(FITTING, rule="other")},
       hooks={"usecase.beforeCreate": "first", "usecase.beforeUpdate": "second"})),  # only 'first'
("a stored source with a use case of its own",
 one(changed(FITTING, inputs={"months": "stored.months"}),
     hooks={"usecase.beforeUpdate": "check"}, resource={"usecase": "own"})),
("a stored source on beforeCreate and beforeUpdate",
 one(changed(FITTING, inputs={"months": "stored.months"}),
     hooks={"usecase.beforeCreate": "check", "usecase.beforeUpdate": "check"})),
("a stored source with a driven afterRead hook",
 one(changed(FITTING, inputs={"months": "stored.months"}),
     hooks={"usecase.beforeUpdate": "check", "driven.afterRead": "reader"})),
("a JsonLogic source of a stored property on beforeCreate",
 one(changed(FITTING, rule="flagged", inputs={"flag": logic("logic.json", {"months": "stored.months"})}))),
("outputs with a use case of its own", one(STORING, resource={"usecase": "own"})),
("outputs with a driven beforeRead hook",
 one(STORING, hooks={"usecase.beforeCreate": "check", "driven.beforeRead": "reader"})),
("a required output that only update gives",
 one(STORING, hooks={"usecase.beforeUpdate": "check"})),          # must be initialized on create: [label, total]
("create gives one required output, update the other",
 weave({"first": changed(STORING, store={"label": "label"}), "second": changed(STORING, store={"total": "total"})},
       hooks={"usecase.beforeCreate": "first", "usecase.beforeUpdate": "second"})),  # ...: [total]
# order inside one binding
("a wrong allow and wrong inputs", one(changed(FITTING, rule="doubled", inputs={}))),      # allow first
("a wrong source and a wrong output",
 one(changed(STORING, inputs={"months": "proposed.title"}, store={"id": "label"}))),       # source first
# context sources (top replaces the context)
("a context source above the rule's bounds", by("context.day", "bounded")),
("a context source outside an enumeration", one(changed(FITTING, rule="named", inputs={"kind": "context.word"}),
                                                top={"context": {"word": "C"}})),
("a context source of a number for a Boolean", by("context.limit", "flagged", "flag")),
("a context source of a number for a text", by("context.limit", "titled", "title")),
("a context source of a fraction for an integer",
 one(changed(FITTING, inputs={"months": "context.ratio"}), top={"context": {"ratio": 2.5}})),
# proposed and stored sides
("a proposed source that is write-only", by("proposed.secret")),                            # OK
("a stored source that is read-only", one(changed(FITTING, inputs={"months": "stored.total"}),
                                          hooks={"usecase.beforeUpdate": "check"})),        # OK
("a stored source that is not required", one(changed(FITTING, inputs={"months": "stored.loose"}),
                                             hooks={"usecase.beforeUpdate": "check"})),     # "...readable..."
("a source of a number for a number", by("proposed.price", "priced", "price")),             # OK
("a source without the rule's bounds", one(changed(FITTING, rule="bounded", inputs={"months": "stored.total"}),
                                           hooks={"usecase.beforeUpdate": "check"})),       # allows values outside
# JsonLogic
("a JsonLogic source of a context fraction",
 one(changed(FITTING, rule="flagged", inputs={"flag": logic("logic.json", {"months": "context.ratio"})},
             checks=[{"proposed": {}, "allowed": True}]), top={"context": {"ratio": 2.5}})),  # OK; INTEGER would fail the example
("a JsonLogic source of a context Boolean",
 one(changed(FITTING, rule="flagged", inputs={"flag": logic("logic.json", {"months": "context.yes"})}),
     top={"context": {"yes": True}})),                                                       # OK at bind
("a JsonLogic source of a property of a union type",
 one(changed(FITTING, rule="flagged", inputs={"flag": logic("logic.json", {"months": "proposed.nick"})}))),  # Expected scalar JsonLogic input
("a JsonLogic source of a property without a type",
 one(changed(FITTING, rule="flagged", inputs={"flag": logic("logic.json", {"months": "proposed.mixed"})}))),
("a JsonLogic source of a read-only property",
 one(changed(FITTING, rule="flagged", inputs={"flag": logic("logic.json", {"months": "proposed.total"})}))),
# outputs
("an output into a property named state without a state",
 one(changed(STORING, store={"state": "label", "total": "total", "label": "label"}))),       # OK
("an output of a label into a text", one(changed(STORING, store={"note": "label", "total": "total", "label": "label"}))),  # OK
("an example whose output exceeds an int32",
 one(changed(STORING, rule="doubled", allow=None, store={"small": "$"},
             checks=[{"proposed": {"months": 2000000000}, "allowed": True, "outputs": {"small": 4000000000}}]))),  # could not be evaluated
# compile
("an archive with a binding that is not versioned", one(FITTING, top={"archive": "archive"})),  # OK if compile allows it
("pins without rules", {k: v for k, v in versioned(selected).items() if k != "rules"}),         # REFUSED: pins require a rule library
```

### Behind the weave schema (a case tests the schema, not bind)
```python
("a rule and a composition", one(changed(FITTING, composition="judged"))),
("no rule, composition or selector", one(changed(FITTING, rule=None))),
("a source of no side", by("months")),
("a JsonLogic input of no side", one(changed(FITTING, rule="flagged", inputs={"flag": logic("logic.json", {"months": "months"})}))),
("an allow path with an empty segment", one(changed(STORING, allow="allowed..x"))),
```

### Need a new fixture file (do not edit `base/`: every answer embeds its schema)
- `base/rules-extra.yaml` (named via `top={"rules": ..., "compositions": None}`), holding: a rule without `returns` (`returns` fallback); a rule whose result is `openapi#/...` with a nullable member or root (`expected non-null result path`); `inputs: {kind: [A]}` with `proposed.kind` (enum outside choices); a string input by a schema with `minLength: 2`/`maxLength: 10` against `proposed.title` (lengths); a record input `openapi#/components/schemas/Verdict` (`incompatible source ... for OBJECT`).
- A second contract `base/openapi-extra.yaml` with: a property `nullable: true`; `exclusiveMinimum: 0` on an integer for `bounded` (Java refuses it: 0 >= 1 is false, though an integer above 0 is at least 1); read-only properties of type number (NUMBER←INTEGER, a fraction stored exactly by `halved`), `[integer, "null"]`, object, array, `format: int64`, `format: date`, `pattern: x` (outputType refusals); and a create-only resource (no PUT) for `checkCreateOutputs` skip and outputs with a driven read hook allowed.
- JsonLogic files: `bom-logic.json` (BOM), `log-logic.json` (`{"log": 1}`, unsupported operator), `two-logic.json` (`{"var":"months"} 1`, trailing data), `latin1-logic.json` (byte 0xFF, `Cannot read` in Java, not `Invalid`). The point is the bind prefix and that these messages are not wrapped as `Invalid JsonLogic document`.
- Versioned: a selector whose enum names an unpinned version, and one whose version differs from the selector in case alone.

## 3. Labels that do not match Java's answer
- **b061 "a required output that create does not give"**: the binding is on beforeCreate and stores `label`, so create does give it; Java answers OK. `required managed outputs must be initialized on create` is not reached. Fix: hook on `usecase.beforeUpdate` only (proposal above).
- **b083 "an example of an output with a fraction"**: Java refuses at the output type (`incompatible result path '$' for output property 'total'`, number into integer) before any example runs. The fraction is never converted. It duplicates b060's branch.
- **b025 "a proposed source that may be null"**: `nick` is `type: [string, "null"]`, not `nullable: true`. Java's null test reads only the keyword `nullable`, and refuses on the kind (`incompatible source 'proposed.nick' for STRING`, since `type` is no text). The null branch is not reached; the case tests a union type.
- **b063**: already recorded in BIND.md (refused as an action not in the contract).
- **b048 "a JsonLogic source for an integer input"**: answer OK, matches the label, but note that it shows that bind does not check the provider's return against the input; only an example would.

## 4. Count
- Unreached and reachable by a binding or weave change alone: 25 (section 2, first list; some rows group several messages: the five context messages count as one).
- Unreached and reachable only with a new fixture file: 16.
- Unreached and behind the weave schema: 4 (one rule/composition/selector; rule input source pattern; JsonLogic input source pattern; result path pattern).
- Unreachable from a weave file: 4 (unknown result path; Problem status != 422; RuleBinding's own constructor checks, including archived non-versioned).
