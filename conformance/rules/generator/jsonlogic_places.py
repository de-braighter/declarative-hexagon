"""The group places of JSONLOGIC.md §4, Q4 to Q12: each line's answer is what a statement of §3.2 gives."""
from jsonlogic_java import java_fraction
from jsonlogic_lines import EVALUATE, decision_line

NULLABLE = "number?"


def place(law, document, answer, returns="string", **fields):
    return decision_line(law, f"{law}: {document}", document, answer, returns=returns, **fields)


def double(value):
    """The exact decimal that Java writes for a double, as J5 answers it."""
    return java_fraction(value)


def failures():
    return [place("Q4", document, EVALUATE) for document in (
        '{"cat":[null]}', '{"cat":["a",null]}', '{"cat":[1,null,"b"]}', '{"substr":[null,1]}',
        '{"substr":[null,0,1]}', '{"substr":["ab",5]}', '{"substr":["ab",3]}', '{"substr":["abc",-9,1]}',
        '{"substr":["abc",-5,4]}', '{"*":[[],1]}', '{"+":[[],1]}', '{"+":[[[]]]}')] + [
        place("Q4", '{"reduce":[[[1,2]],{"var":"current.a"},0]}', EVALUATE, returns="number")]


def equality():
    return [place("Q5", document, answer, returns="boolean") for document, answer in (
        ('{"==":[0,-0]}', False), ('{"===":[0,-0]}', True), ('{"==":[{"/":[0,0]},{"/":[0,0]}]}', True),
        ('{"===":[{"/":[0,0]},{"/":[0,0]}]}', False), ('{"==":[1,"1"]}', True), ('{"==":[1,"1.0"]}', True),
        ('{"==":[0,""]}', True), ('{"==":[0," "]}', True), ('{"==":[1,true]}', True), ('{"==":[0,false]}', True),
        ('{"==":[2,true]}', False), ('{"!=":[2,"2"]}', False))]


def texts_of_numbers():
    return [place("Q6", document, answer) for document, answer in (
        ('{"cat":[1]}', "1"), ('{"cat":[1.5]}', "1.5"), ('{"cat":[10000000]}', "1.0E7"),
        ('{"cat":[0.0001]}', "1.0E-4"), ('{"cat":[4.9e-324]}', "4.9E-324"), ('{"cat":["a",2,"b"]}', "a2b"),
        ('{"cat":[[1,"a",null],""]}', "[1.0, a, null]"), ('{"cat":[2.0]}', "2"), ('{"substr":[1,0]}', "1.0"),
        ('{"substr":[10000000,0,3]}', "1.0"))] + [place("Q6", document, answer, returns="boolean")
                                                for document, answer in (('{"in":[1.5,"a1.5"]}', True),
                                                                        ('{"in":[1,"a1"]}', False),
                                                                        ('{"in":[1,"a1.0"]}', True))]


def numbers_of_texts():
    return [place("Q7", document, answer, returns=NULLABLE) for document, answer in (
        ('{"+":[" 1 ",1]}', 2), ('{"+":["0x1p3",0]}', 8), ('{"+":["1.",0]}', 1), ('{"+":[".5",0]}', double(0.5)),
        ('{"+":["2d",0]}', 2), ('{"+":["+3",0]}', 3), ('{"+":["abc",1]}', None), ('{"+":["0x10",0]}', None),
        ('{"+":["\\u00001\\u0000",0]}', 1), ('{"+":["NaN",0]}', EVALUATE), ('{"+":["0x1.8p1F",0]}', 3))] + [
        place("Q7", document, answer, returns="boolean")
        for document, answer in (('{"<":["abc",1]}', False), ('{">":["Infinity",1]}', True))]


LIST_OF_TWO = "[[5,6]]"


def mapped(path):
    return '{"cat":["-",{"map":[%s,{"var":%s}]}]}' % (LIST_OF_TWO, path)


def paths():
    name_x = {"inputs": {"x": "string?"}, "facts": [("x", "null")]}
    return [
        place("Q8", '{"cat":["-",{"missing":["x","y"]}]}', "-[y]", **name_x),
        place("Q8", '{"cat":["-",{"missing":"x"}]}', "-[x]"),
        place("Q8", '{"cat":["-",{"missing":["x"]}]}', "-[]", inputs={"x": "string"}, facts=[("x", '"q"')]),
        place("Q8", '{"var":"a.b"}', None, returns="string?", inputs={"a.b": "string"}, facts=[("a.b", '"z"')]),
        place("Q8", '{"var":"x."}', "q", inputs={"x": "string"}, facts=[("x", '"q"')]),
        place("Q8", '{"var":"x.."}', "q", inputs={"x": "string"}, facts=[("x", '"q"')]),
        place("Q8", mapped('"1"'), "-[6.0]"), place("Q8", mapped('"+1"'), "-[6.0]"),
        place("Q8", mapped('"\u0661"'), "-[6.0]"), place("Q8", mapped('"\u0660"'), "-[5.0]"),
        place("Q8", mapped('"0"'), "-[5.0]"),
    ]


def doubles():
    sums = (('{"+":[0.1,0.2]}', 0.1 + 0.2), ('{"*":[0.1,3]}', 0.1 * 3), ('{"-":[0.3,0.1]}', 0.3 - 0.1),
            ('{"/":[1,3]}', 1 / 3), ('{"/":[2,3]}', 2 / 3), ('{"+":[1e15,0.3]}', 1e15 + 0.3),
            ('{"%":[7,3]}', 1.0), ('{"%":[-7,3]}', -1.0), ('{"-":[0.1]}', -0.1))
    return [place("Q9", document, double(value), returns="number") for document, value in sums] + [
        place("Q9", document, EVALUATE, returns="number")
        for document in ('{"*":["1e200","1e200"]}', '{"+":[9007199254740991,1]}', '{"/":[1,0]}')]


def spreads():
    return [place("Q10", document, answer, returns=returns) for document, answer, returns in (
        ('{"!":[[0]]}', True, "boolean"), ('{"!":[[1]]}', False, "boolean"), ('{"!!":[[0]]}', False, "boolean"),
        ('{"!!":[["a"]]}', True, "boolean"), ('{"+":[[1,2]]}', 3, "number"), ('{"*":[[2,3]]}', 6, "number"),
        ('{"-":[[5,2]]}', 3, "number"), ('{"max":[[1,5,3]]}', 5, "number"), ('{"min":[[4,2]]}', 2, "number"),
        ('{"cat":[["a","b"]]}', "ab", "string"), ('{"in":[["a","abc"]]}', True, "boolean"))]


def arithmetic():
    return [place("Q11", document, answer, returns=NULLABLE) for document, answer in (
        ('{"-":[10,1,1]}', 9), ('{"/":[8,2,2]}', 4), ('{"%":[7,4,2]}', 3), ('{"-":[5]}', -5), ('{"/":[5]}', None),
        ('{"+":[]}', None), ('{"*":[]}', None), ('{"-":[]}', None), ('{"+":[true,1]}', None),
        ('{"+":[null,1]}', None), ('{"-":[[1],1]}', None), ('{"+":[[[3]],1]}', 4), ('{"-":[10,1,"x"]}', None))]


def comparisons():
    return [place("Q12", document, answer, returns="boolean") for document, answer in (
        ('{"<":[1,2,3,0]}', True), ('{">":[3,2,1]}', True), ('{"<":[1,3,2]}', False), ('{"<=":[1,1,2]}', True),
        ('{"<":["10","9"]}', False), ('{"<":[null,1]}', False), ('{"<":[true,2]}', False), ('{">":[[2],1]}', False),
        ('{"<":[1]}', EVALUATE), ('{">=":[]}', EVALUATE), ('{"<":[1,2]}', True), ('{">":["b","a"]}', False))]


def first_places():
    return (failures() + equality() + texts_of_numbers() + numbers_of_texts() + paths() + doubles() + spreads()
            + arithmetic() + comparisons())
