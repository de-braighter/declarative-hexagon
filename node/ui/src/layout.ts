import { isList, isObject, type Json, membersOf } from "@de-braighter/hexagon-core";
import type { Drawing, ViewObject } from "./drawing.ts";
import { memberAt } from "./node-text.ts";

/**
 * How a page arranges what the contract gives: sections of the fields of an item, a tone for each value of a choice,
 * and a field that shows only while another holds one of some values, as Java's Layout draws them. It decides
 * nothing that the application decides. A member of the wrong form is left out here, since the schema names it.
 */

/** The tones that a page knows, as the schema of ui.yaml lists them. */
const TONES: ReadonlySet<string> = new Set(["neutral", "info", "success", "warning", "danger"]);

const ID = "id";

const isText = (value: Json | undefined): value is string => typeof value === "string";

/** The sections of an item: each names fields of the page, which has none for the id, and no field stands in two. */
export const addSections = (
  drawing: Drawing,
  where: string,
  own: Json | undefined,
  properties: ReadonlyMap<string, Json>,
  page: ViewObject,
): void => {
  const given = memberAt(own, "sections");
  if (!isList(given)) {
    return;
  }
  const placed = new Set<string>();
  const sectionOf = (section: Json): Json => {
    const names = memberAt(section, "fields");
    const fields = (isList(names) ? names : []).filter(isText);
    for (const name of fields) {
      if (name === ID || !properties.has(name)) {
        drawing.problems.push(`${where}: sections: '${name}' is no field of the page`);
      } else if (placed.has(name)) {
        drawing.problems.push(`${where}: sections: '${name}' stands in more than one section`);
      }
      placed.add(name);
    }
    return { title: memberAt(section, "title") ?? null, fields };
  };
  page.sections = given.filter(isSection).map(sectionOf);
};

const isSection = (section: Json): boolean =>
  isObject(section) && isText(memberAt(section, "title")) && isList(memberAt(section, "fields"));

/** A tone for each value of a choice. Only a value that the contract names may have one. */
export const addTones = (
  drawing: Drawing,
  where: string,
  property: Json,
  own: Json | undefined,
  field: ViewObject,
): void => {
  const given = memberAt(own, "tones");
  if (!isObject(given)) {
    return;
  }
  if (!hasChoices(property)) {
    drawing.problems.push(`${where}: tones: only a choice has tones`);
    return;
  }
  const tones: [string, Json][] = [];
  for (const [value, tone] of membersOf(given)) {
    if (!isValueOf(property, value)) {
      drawing.problems.push(`${where}: tones: the contract has no value '${value}'`);
    }
    if (isText(tone) && TONES.has(tone)) {
      tones.push([value, tone]);
    }
  }
  field.tones = Object.fromEntries(tones);
};

/** Where a field hangs on another: its place, its name, and the properties of its item, or none for an entry or an input. */
export interface WhenSource {
  readonly where: string;
  readonly name: string;
  readonly own: Json | undefined;
  readonly item: ReadonlyMap<string, Json> | undefined;
}

/** The field shows while another choice of the same item holds one of the values. */
export const addWhen = (drawing: Drawing, source: WhenSource, field: ViewObject): void => {
  const given = memberAt(source.own, "when");
  if (!isObject(given)) {
    return;
  }
  if (source.item === undefined) {
    drawing.problems.push(`${source.where}: when: only a field of an item shows when`);
    return;
  }
  const { item } = source;
  const valuesOf = ([other, values]: readonly [string, Json]): [string, Json][] =>
    // The schema allows only a list of texts for each other field; a value of another form is left out.
    isList(values) ? [[other, whenValuesOf(drawing, source, other, item.get(other), values)]] : [];
  field.when = Object.fromEntries(membersOf(given).flatMap(valuesOf));
};

const whenValuesOf = (
  drawing: Drawing,
  source: WhenSource,
  other: string,
  choice: Json | undefined,
  values: readonly Json[],
): Json[] => {
  const where = `${source.where}: when`;
  const isChoice = hasChoices(choice);
  if (other === source.name) {
    drawing.problems.push(`${where}: a field cannot hang on itself`);
  } else if (choice === undefined) {
    drawing.problems.push(`${where}: the contract has no property '${other}'`);
  } else if (!isChoice) {
    drawing.problems.push(`${where}: '${other}' is no choice`);
  }
  const texts = values.filter(isText);
  for (const value of texts) {
    if (isChoice && !isValueOf(choice, value)) {
      drawing.problems.push(`${where}: the contract has no value '${value}' of '${other}'`);
    }
  }
  return texts;
};

/** Whether the contract gives the values that a property may hold. */
export const hasChoices = (property: Json | undefined): boolean => isList(memberAt(property, "enum"));

/** Whether the contract names the text among the values of a choice. */
export const isValueOf = (property: Json | undefined, text: string): boolean => {
  const values = memberAt(property, "enum");
  return isList(values) && values.some((value) => value === text);
};
