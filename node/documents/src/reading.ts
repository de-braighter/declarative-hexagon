// Reads the expressions of a definition against what is known of the data, without the data.
import { hasPlaceholder, labelledOf, PLACEHOLDER } from "./cells.ts";
import { readExpression, type Expressions } from "./context.ts";
import { ExpressionKind, textOf, type Binary, type Call, type Expression } from "./expression.ts";
import { knownOfRow, mayBeAbsent, shapeOfPath, type Known } from "./known.ts";
import { isRecord } from "./record.ts";
import { Kind, type Shape } from "./shape.ts";

/**
 * The marks of a header or a footer. They are no paths: only written just so, in a text, do they
 * stand for the page.
 */
const PAGE_MARKS = ["page", "pages"];
/** These two take a value that is none; every other operator and `round` need a number or a text. */
const TAKES_NO_VALUE = ["==", "!="];

/** Refuses an operand that may hold no value where one is needed, since the build would fail on such data. */
function refuseAnAbsentOperand(operand: Expression, whole: Expression, known: Known): void {
  if (operand.kind === ExpressionKind.path && mayBeAbsent(operand.path, known)) {
    throw new Error(
      `"${textOf(whole)}": "${operand.path}" may hold no value; ` +
        `show the block only if it holds one, with if: ${operand.path}`,
    );
  }
}

function judgeBinary(binary: Binary, known: Known): void {
  judge(binary.left, known);
  judge(binary.right, known);
  if (!TAKES_NO_VALUE.includes(binary.operator)) {
    refuseAnAbsentOperand(binary.left, binary, known);
    refuseAnAbsentOperand(binary.right, binary, known);
  }
}

/** `sum(list, expression)` reads its expression in a row of the list; a row without a value adds nothing. */
function judgeSum(list: Expression, addend: Expression, known: Known): void {
  judge(list, known);
  if (list.kind === ExpressionKind.path) {
    judge(addend, knownOfRow(shapeOfPath(list.path, known), list.path, known));
  }
}

function judgeCall(call: Call, known: Known): void {
  const [first, second, ...others] = call.inputs;
  if (call.name === "sum" && first && second && others.length === 0) {
    judgeSum(first, second, known);
    return;
  }
  for (const input of call.inputs) {
    judge(input, known);
    if (call.name === "round") {
      refuseAnAbsentOperand(input, call, known);
    }
  }
}

/** Refuses a path that the shape does not hold, and a value that may be none where one is needed. */
function judge(expression: Expression, known: Known): void {
  switch (expression.kind) {
    case ExpressionKind.path:
      shapeOfPath(expression.path, known);
      return;
    case ExpressionKind.binary:
      judgeBinary(expression, known);
      return;
    case ExpressionKind.call:
      judgeCall(expression, known);
      return;
    default:
  }
}

/**
 * Reads an expression: in the core it must compute nothing, and with a shape each of its paths
 * must lie in the shape.
 *
 * @returns the shape of what the expression reads where that is one path, a truth value where it
 *   is anything else, and undefined without a shape
 */
export function shapeOfExpression(
  source: unknown,
  expressions: Expressions,
  known?: Known,
): Shape | undefined {
  const { expression } = readExpression(String(source), expressions);
  if (!known) {
    return undefined;
  }
  judge(expression, known);
  return expression.kind === ExpressionKind.path
    ? shapeOfPath(expression.path, known)
    : Kind.boolean;
}

/** The path that a condition asks for, where it is one path and nothing else. */
export function pathOfCondition(source: unknown, expressions: Expressions): string | undefined {
  const { expression } = readExpression(String(source), expressions);
  return expression.kind === ExpressionKind.path ? expression.path : undefined;
}

/** The scope of one row of the list that the expression reads, or undefined without a shape. */
export function knownOfRows(
  source: unknown,
  expressions: Expressions,
  known?: Known,
): Known | undefined {
  const list = shapeOfExpression(source, expressions, known);
  return known && list !== undefined ? knownOfRow(list, String(source), known) : undefined;
}

/** Reads each {expression} of a text. In a header or a footer, {page} and {pages} are marks. */
export function readText(text: unknown, expressions: Expressions, known?: Known): void {
  for (const [, source = ""] of String(text).matchAll(PLACEHOLDER)) {
    if (!(known?.band && PAGE_MARKS.includes(source))) {
      shapeOfExpression(source, expressions, known);
    }
  }
}

/**
 * Reads what a field, a column or a total shows: an expression, or a text with placeholders. It
 * is no text of the page, so {page} is a path here, as it is for the build.
 */
export function readValue(source: unknown, expressions: Expressions, known?: Known): void {
  const text = String(source);
  if (!hasPlaceholder(text)) {
    shapeOfExpression(text, expressions, known);
    return;
  }
  for (const [, inner = ""] of text.matchAll(PLACEHOLDER)) {
    shapeOfExpression(inner, expressions, known);
  }
}

/**
 * Reads the fields of a block or the columns of a table. What is neither a map nor a list, the
 * build refuses.
 */
export function readLabelled(value: unknown, expressions: Expressions, known?: Known): void {
  if (!isRecord(value) && !Array.isArray(value)) {
    return;
  }
  for (const { source } of labelledOf(value)) {
    readValue(source, expressions, known);
  }
}
