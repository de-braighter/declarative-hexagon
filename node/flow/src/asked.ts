import {
  type Json,
  type JsonObject,
  jsonOfText,
  type Question,
  type RuleBinding,
  type RuleFacts,
  textOfJson,
} from "@de-braighter/hexagon-core";
import { missingItemsProblemOf } from "./problem.ts";

/** A question of a rule with what it was told: the JSON text of the value, in one form for each value. */
export interface Asked {
  readonly question: Question;
  readonly answer: string;
}

/** Asks a store about its items and those of others, or answers nothing if a reference names no item. */
export type Ask = (question: Question) => Promise<string | undefined>;

/** The facts together with what the rule wants to know of other items, and the questions that led to it. */
export const askedFactsOf = async (
  binding: RuleBinding,
  facts: RuleFacts,
  ask: Ask | undefined,
): Promise<{ readonly facts: RuleFacts; readonly asked: readonly Asked[] }> => {
  if (binding.asks.size === 0) {
    return { facts, asked: [] };
  }
  const answersByInput: string[] = [];
  const asked: Asked[] = [];
  for (const [input, question] of binding.questionsOf(facts)) {
    const answer = await answerTo(question, ask);
    answersByInput.push(`${textOfJson(input)}:${answer}`);
    asked.push({ question, answer });
  }
  return { facts: { ...facts, others: objectOf(jsonOfText(`{${answersByInput.join(",")}}`, false)) }, asked };
};

const answerTo = async (question: Question, ask: Ask | undefined): Promise<string> => {
  if (ask === undefined) {
    // The start gives each resource whose rules ask others a store that can be asked.
    throw new Error(`The store cannot be asked about ${question.of}`);
  }
  const answer = await ask(question);
  if (answer !== undefined) {
    return answer;
  }
  // Only a question by a reference has no answer. A sum and a count always have one.
  throw missingItemsProblemOf(question.reference === undefined ? [] : [question.reference]);
};

const objectOf = (value: Json): JsonObject => {
  if (typeof value !== "object" || value === null || Array.isArray(value)) {
    throw new Error("The answers are an object");
  }
  return value as JsonObject;
};
