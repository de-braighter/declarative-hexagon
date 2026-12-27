import type { DocumentForm } from "@de-braighter/hexagon-flow";
import { ContentType } from "./request.ts";

const TOKEN = "[!#$%&'*+.^_`|~0-9A-Za-z-]+";

/** A range such as text/*, with whatever parameters follow it. */
const RANGE = new RegExp(`^(${TOKEN})/(${TOKEN})[ \\t]*(?:;(.*))?$`, "s");
const NAMES_WEIGHT = /^[ \t]*q=/i;
/** A weight in thousandths at most: 0, 0.5 or 1.000. */
const WEIGHT = /^[ \t]*q=(0(?:\.[0-9]{0,3})?|1(?:\.0{0,3})?)[ \t]*$/i;

/** How closely a range names a media type: not at all, every type, those of one kind, or this one. */
const Closeness = { none: -1, any: 0, kind: 1, exact: 2 } as const;
type Closeness = (typeof Closeness)[keyof typeof Closeness];

interface Range {
  readonly type: string;
  readonly subtype: string;
  readonly weight: number;
}

/**
 * The form that a caller prefers to JSON in the header Accept, as RFC 9110 weighs its ranges, or undefined. JSON is
 * the form of the contract that every caller understands, so it stays the answer to a caller who asks for nothing,
 * for several forms alike, or for none that is there. Of two forms that weigh the same, the contract's first counts.
 */
export const acceptedFormOf = (
  accept: string | undefined,
  forms: readonly DocumentForm[],
): DocumentForm | undefined => {
  const ranges = (accept ?? "").split(",").flatMap(rangesOf);
  let chosen: DocumentForm | undefined;
  let most = weightOf(ContentType.json, ranges);
  for (const form of forms) {
    const weight = weightOf(form.mediaType, ranges);
    if (weight > most) {
      chosen = form;
      most = weight;
    }
  }
  return chosen;
};

/** The weight of the range that names the type most closely, or 0 where none does. */
const weightOf = (mediaType: string, ranges: readonly Range[]): number => {
  const closest = Math.max(Closeness.none, ...ranges.map((range) => closenessOf(range, mediaType)));
  const range = ranges.find((one) => closenessOf(one, mediaType) === closest);
  return closest === Closeness.none || range === undefined ? 0 : range.weight;
};

const closenessOf = ({ type, subtype }: Range, mediaType: string): Closeness => {
  if (mediaType === `${type}/${subtype}`) {
    return Closeness.exact;
  }
  if (subtype !== "*") {
    return Closeness.none;
  }
  if (type === "*") {
    return Closeness.any;
  }
  return mediaType.startsWith(`${type}/`) ? Closeness.kind : Closeness.none;
};

/** The range that a part of the header writes, or none where it writes none that can be weighed. */
const rangesOf = (written: string): readonly Range[] => {
  const [, type, subtype, parameters = ""] = RANGE.exec(written.trim()) ?? [];
  if (type === undefined || subtype === undefined) {
    return [];
  }
  const named = parameters.split(";").find((parameter) => NAMES_WEIGHT.test(parameter));
  const weight = named === undefined ? "1" : WEIGHT.exec(named)?.[1];
  return weight === undefined
    ? []
    : [{ type: type.toLowerCase(), subtype: subtype.toLowerCase(), weight: Number(weight) }];
};
