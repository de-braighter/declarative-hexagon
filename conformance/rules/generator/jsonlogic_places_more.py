"""The group places of JSONLOGIC.md §4, Q13 to Q20, and the names and characters that §4 asks for."""
from fractions import Fraction

from jsonlogic_lines import EVALUATE, decision_line

ONE_TEXT = {"inputs": {"x": "string"}, "facts": [("x", '"a"')]}
NEGATIVE_ZERO = {"inputs": {"x": "number"}, "facts": [("x", "-0")]}


def place(law, document, answer, returns="string", label="", **fields):
    return decision_line(law, f"{law}: {document}{label}", document, answer, returns=returns, **fields)


def truth():
    return [place("Q13", document, answer, returns=returns) for document, answer, returns in (
        ('{"!":[null]}', True, "boolean"), ('{"!":[0]}', True, "boolean"), ('{"!":[-0]}', True, "boolean"),
        ('{"!":[{"/":[0,0]}]}', True, "boolean"), ('{"!":[""]}', True, "boolean"), ('{"!":["0"]}', False, "boolean"),
        ('{"if":[[],"t","f"]}', "f", "string"), ('{"if":[{"var":""},"t","f"]}', "t", "string"),
        ('{"and":[1,"a",0,"b"]}', 0, "number"), ('{"or":[0,"",null]}', None, "string?"),
        ('{"or":[0,"x"]}', "x", "string"), ('{"and":[1,2]}', 2, "number"))]


def loose_equality():
    return [place("Q14", document, answer, returns="boolean") for document, answer in (
        ('{"==":["false",true]}', True), ('{"==":["",false]}', True), ('{"==":["a",false]}', False),
        ('{"==":[[],0]}', True), ('{"==":[[1],1]}', False), ('{"==":[[],""]}', True), ('{"==":[[],[]]}', True),
        ('{"===":[[0],[-0]]}', False), ('{"===":[[0],[0]]}', True), ('{"!==":[[0],[-0]]}', True),
        ('{"!=":["false",true]}', False))]


def mapped(key, items="[[5,6,7]]"):
    return '{"cat":["-",{"map":[%s,{"var":%s}]}]}' % (items, key)


def variables():
    return [
        place("Q15", '{"var":["q",{"var":"x"}]}', None, returns="string?", **ONE_TEXT),
        place("Q15", '{"var":["x","d"]}', "d", inputs={"x": "string?"}, facts=[("x", "null")]),
        place("Q15", '{"var":["q","d"]}', "d", **ONE_TEXT),
        place("Q15", '{"cat":["-",{"var":null}]}', "-{x=a}", **ONE_TEXT),
        place("Q15", '{"cat":["-",{"var":[]}]}', "-{x=a}", **ONE_TEXT),
        place("Q15", '{"var":""}', EVALUATE, **ONE_TEXT),
        place("Q15", mapped("1.9"), "-[6.0]"), place("Q15", mapped('{"/":[0,0]}'), "-[5.0]"),
        place("Q15", mapped("-0.5"), "-[5.0]"),
        place("Q15", '{"var":[1,"d"]}', "d", **ONE_TEXT),
        place("Q15", '{"var":1}', None, returns="string?", **ONE_TEXT),
        place("Q15", '{"var":["a.b","d"]}', "d", inputs={"a.b": "string"}, facts=[("a.b", '"z"')]),
        place("Q15", mapped('"x"', '[["p","q"]]'), EVALUATE),
    ]


SELF_REDUCE = ('{"reduce":[[1,2],{"if":[{"==":[{"var":"current"},2]},{"cat":["-",{"var":""}]},{"var":""}]},0]}')


def mappings():
    two = {"inputs": {"x": "number", "y": "string?"}, "facts": [("x", "0"), ("y", "null")]}
    turned = {"inputs": {"b": "boolean", "a": "string"}, "facts": [("a", '"a b"'), ("b", "true")]}
    whole = '{"cat":["-",{"var":""}]}'
    return [
        place("Q16", whole, "-{x=0.0}", inputs={"x": "number"}, facts=[("x", "0")]),
        place("Q16", whole, "-{x=0.0, y=null}", **two),
        place("Q16", whole, "-{b=true, a=a b}", **turned),
        place("Q16", whole, "-{x=1.0E7}", inputs={"x": "number"}, facts=[("x", "10000000")]),
        place("Q16", whole, "-{=e}", inputs={"": "string"}, facts=[("", '"e"')]),
        place("Q16", '{"reduce":[[1],{"cat":["-",{"var":""}]},0]}', "-{current=1.0, accumulator=0.0}"),
        place("Q16", '{"reduce":[[1,2],{"cat":["-",{"var":""}]},0]}',
              "-{current=2.0, accumulator=-{current=1.0, accumulator=0.0}}"),
        place("Q16", '{"reduce":[["a"],{"cat":[{"var":""}]},null]}', "{current=a, accumulator=null}"),
        place("Q16", SELF_REDUCE, "-{current=2.0, accumulator=(this Map)}"),
        place("Q16", '{"cat":[{"var":""},"!"]}', "{x=a}!", **ONE_TEXT),
    ]


def operands():
    return [place("Q17", document, answer, returns=returns) for document, answer, returns in (
        ('{"cat":["-",{"map":[null,{"var":""}]}]}', "-[]", "string"),
        ('{"cat":["-",{"map":[5,{"var":""}]}]}', "-[]", "string"),
        ('{"reduce":[null,{"var":"current"},7]}', 7, "number"), ('{"reduce":["a",{"var":"current"},7]}', 7, "number"),
        ('{"all":[null,true]}', False, "boolean"), ('{"all":[[],true]}', False, "boolean"),
        ('{"some":[null,true]}', False, "boolean"), ('{"none":[null,true]}', True, "boolean"),
        ('{"filter":[5,true]}', EVALUATE, "string"), ('{"all":["a",true]}', EVALUATE, "boolean"),
        ('{"some":[1,true]}', EVALUATE, "boolean"), ('{"none":[true,true]}', EVALUATE, "boolean"))]


def substrings():
    return [place("Q18", document, answer) for document, answer in (
        ('{"substr":["abcdef",1,2147483647]}', ""), ('{"substr":["abcdef",{"/":[0,0]}]}', "abcdef"),
        ('{"substr":["abcdef",-1e10]}', ""), ('{"substr":["abcdef",1.9]}', "bcdef"), ('{"substr":["abcdef",-2]}', "ef"),
        ('{"substr":["abcdef","1"]}', EVALUATE), ('{"substr":["abcdef",1,"2"]}', EVALUATE),
        ('{"substr":["abcdef",1,2]}', "bc"), ('{"substr":["abc",3]}', ""),
        ('{"substr":["a\\ud83d\\ude00b",1,1]}', "\ud83d"), ('{"substr":["\\ud83d\\ude00",1]}', "\ude00"),
        ('{"substr":["a\\ud83d\\ude00",0,2]}', "a\ud83d"))]


def missings():
    on_item = '{"cat":["-",{"map":[[1],%s]}]}'
    return [place("Q19", document, answer, **fields) for document, answer, fields in (
        ('{"cat":["-",{"missing":[1]}]}', "-[1.0]", {}), ('{"cat":["-",{"missing":[1.5]}]}', "-[1.5]", {}),
        ('{"cat":["-",{"missing":[1,"x"]}]}', "-[1.0]", ONE_TEXT),
        (on_item % '{"missing":["a","b"]}', "-[[a, b]]", {}), (on_item % '{"missing":"a"}', "-[[a]]", {}),
        (on_item % '{"missing_some":[1,["a"]]}', "-[[a]]", {}), (on_item % '{"missing_some":[0,["a"]]}', "-[[]]", {}),
        (on_item % '{"missing_some":[-1,["a","b"]]}', "-[[]]", {}),
        (on_item % '{"missing_some":[2.5,["a","b"]]}', "-[[a, b]]", {}),
        ('{"cat":["-",{"missing_some":["1",["x"]]}]}', EVALUATE, ONE_TEXT),
        ('{"cat":["-",{"missing_some":[null,["x"]]}]}', EVALUATE, ONE_TEXT))]


def zeros():
    return [place("Q20", document, answer, returns=returns, **fields) for document, answer, returns, fields in (
        ('{"==":[{"var":"x"},-0]}', False, "boolean", NEGATIVE_ZERO),
        ('{"==":[{"var":"x"},0]}', True, "boolean", NEGATIVE_ZERO),
        ('{"===":[{"var":"x"},-0]}', True, "boolean", NEGATIVE_ZERO),
        ('{"var":"x"}', Fraction(0), "number", NEGATIVE_ZERO), ("-0", Fraction(0), "number", {}),
        ('{"-":[0]}', Fraction(0), "number", {}), ('{"*":[-1,0]}', Fraction(0), "number", {}),
        ('{"==":[-0,-0]}', True, "boolean", {}), ('{"==":[0,-0]}', False, "boolean", {}),
        ('{"cat":["-",{"var":"x"}]}', "-0", "string", NEGATIVE_ZERO),
        ('{"!":[{"var":"x"}]}', True, "boolean", NEGATIVE_ZERO))]


def characters():
    lone = {"inputs": {"x": "string"}, "facts": [("x", '"\\ud800"')]}
    return [
        place("Q6", '{"cat":["\\ud83d","\\ude00"]}', "\U0001f600"),
        place("Q6", '{"in":["\\ud83d","a\\ud83d\\ude00"]}', True, returns="boolean"),
        place("Q6", '{"var":"x"}', "\ud800", label=" of a lone surrogate", **lone),
        place("Q6", '{"cat":[{"var":"x"},"b"]}', "\ud800b", **lone),
        place("Q6", '"\\udfff"', "\udfff"),
    ]


def more_places():
    return (truth() + loose_equality() + variables() + mappings() + operands() + substrings() + missings()
            + zeros() + characters())
