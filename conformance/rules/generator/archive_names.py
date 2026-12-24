"""The groups changed names and listings of ARCHIVE.md §5, whose answers follow from A4 and A5 alone."""
HEX = "0123456789abcdef"


def identifier(chance):
    return "".join(chance.choice(HEX) for _ in range(64))


def name_variants(evidence):
    return [evidence[:63], evidence + "0", evidence.upper(), f"../decisions/{evidence}", "", evidence[:63] + "g",
            " " + evidence[1:], evidence[:32] + "/" + evidence[33:]]


def names_changed(chance, records, line, files_of, release_id):
    rows = []
    for record in chance.sample(records, 4):
        for variant in name_variants(record["evidence"]):
            rows.append(line("A4", "changed names", f"the identifier {variant[:20]}...", "read", record,
                             oracle="generator", evidence=variant, **{"class": "read"}))
    for index, record in enumerate(chance.sample(records, 12)):
        files = files_of(record)
        gone = f"decisions/{record['evidence']}" if index % 2 else f"releases/{release_id(record)}"
        what = "missing" if index < 8 else "folder"
        if what == "missing":
            del files[gone]
        else:
            files[gone] = {"folder": True}
        rows.append(line("A4", "changed names", f"a {what} {gone.split('/')[0]} file", "read", record,
                         oracle="generator", files=files, **{"class": "read"}))
    return rows


LISTING_KINDS = 5


def listing_line(chance, record, line, index):
    """A5: the valid names of regular files, sorted, without reading them; temporary names and folders are left out."""
    valid = sorted({identifier(chance) for _ in range(chance.randrange(4))})
    invalid = [chance.choice(["x", "A" * 64, "0" * 63, "0" * 65, "decision-1.tmp", ".hidden"]) for _ in range(2)]
    files = {f"decisions/{name}": "not read" for name in valid + invalid}
    kind = index % LISTING_KINDS
    if kind == 1:
        files[f"decisions/{identifier(chance)}"] = {"folder": True}
    if kind == 2:
        return line("A5", "listings", "no folder of decisions", "list", record, oracle="generator", files={},
                    expected=[], **{"class": "value"})
    if kind == 3:
        return line("A5", "listings", "an empty folder of decisions", "list", record, oracle="generator",
                    files={"decisions": {"folder": True}}, expected=[], **{"class": "value"})
    if kind == 4:
        return line("A5", "listings", "decisions as a file", "list", record, oracle="generator",
                    files={"decisions": "a file"}, **{"class": "list"})
    return line("A5", "listings", f"a folder of {len(valid)} decisions", "list", record, oracle="generator",
                files=files, expected=valid, **{"class": "value"})


def listings(chance, records, line):
    return [listing_line(chance, chance.choice(records), line, index) for index in range(30)]
