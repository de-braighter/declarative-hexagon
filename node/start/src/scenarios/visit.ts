import {
  elementsOf,
  isList,
  isObject,
  type Json,
  type JsonObject,
  jsonOfText,
  memberOf,
  Operations,
  type Resource,
  SearchParameter,
  segmentOf,
  textAt,
  textOfJson,
} from "@de-braighter/hexagon-core";
import { HttpStatus } from "@de-braighter/hexagon-flow";
import { type Answer, bodyTextOf, type Endpoint, Header } from "@de-braighter/hexagon-rest";
import { itemFailureOf, listFailureOf, refusalFailureOf } from "./judged-answer.ts";
import { nameOfStep, type Step } from "./step.ts";
import { bodyOf, detailOf, queryOf, requestOf, type Sent } from "./step-request.ts";

/** What a person has seen of an item, with its version where the contract answers one. */
interface Seen {
  readonly item: JsonObject;
  readonly tag?: string;
}

/** The tag of a person who has never seen the item. It fits no version. */
const NEVER_SEEN = '"never-seen"';

/** One scenario, played by requests to an application that nobody has used yet, without a port. */
export class Visit {
  private readonly endpoint: Endpoint;
  private readonly idsByName = new Map<string, string>();
  private readonly namesById = new Map<string, string>();
  /** By person and item: everybody acts on what they have seen themselves. */
  private readonly seenByPersonAndItem = new Map<string, Seen>();

  constructor(endpoint: Endpoint) {
    this.endpoint = endpoint;
  }

  /** Takes the steps in their order. Answers what went wrong first, or undefined. */
  async failureOf(steps: readonly Step[]): Promise<string | undefined> {
    for (const step of steps) {
      const failure = await this.failureOfStep(step);
      if (failure !== undefined) {
        return `${nameOfStep(step)}: ${failure}`;
      }
    }
    return undefined;
  }

  private async failureOfStep(step: Step): Promise<string | undefined> {
    const answer = await this.answerOf(step);
    const text = bodyTextOf(answer);
    const body = text === "" ? undefined : jsonOfText(text);
    if (step.refusal !== undefined) {
      return refusalFailureOf(step.refusal, answer.status, body);
    }
    if (answer.status !== step.operation.status) {
      return `refused with ${answer.status}, ${detailOf(body)}`;
    }
    const failure = await this.failureOfAnswer(step, body ?? null);
    if (failure === undefined) {
      await this.remember(step, answer, body ?? null);
    }
    return failure;
  }

  /** Does the step. Whoever changes an item looks at it first, unless they have seen it before. */
  private async answerOf(step: Step): Promise<Answer> {
    const { resource, operation, person, item } = step;
    const changed = operation.name === Operations.read.name ? undefined : item;
    const looked =
      changed === undefined || this.seenOf(person, changed) !== undefined
        ? undefined
        : await this.look(resource, person, changed);
    const seen = changed === undefined ? undefined : this.seenOf(person, changed);
    const query = queryOf(step, this.idsByName);
    const body = bodyOf(step, seen?.item, this.idsByName);
    const answer = await this.send(person, {
      operation,
      path: `${this.pathOf(resource, item)}${operation.isAction ? `/${segmentOf(operation)}` : ""}`,
      ...(query === undefined ? {} : { query }),
      ...(changed !== undefined && resource.versioning.expected ? { ifMatch: seen?.tag ?? NEVER_SEEN } : {}),
      ...(body === undefined ? {} : { body }),
    });
    // Who has never seen an item that is gone has no form to fill, so an empty one is not what is wrong.
    const isGone = answer.status === HttpStatus.badRequest && looked?.status === HttpStatus.notFound;
    return isGone ? looked : answer;
  }

  private pathOf(resource: Resource, item: string | undefined): string {
    return item === undefined ? resource.path : `${resource.path}/${this.idsByName.get(item)}`;
  }

  private seenOf(person: string | undefined, item: string): Seen | undefined {
    return this.seenByPersonAndItem.get(keyOf(person, item));
  }

  private async send(person: string | undefined, sent: Sent): Promise<Answer> {
    return this.endpoint(requestOf(person, sent));
  }

  /** What a person sees of an item now, where the contract lets items be read. Who has seen it before remembers that. */
  private async look(
    resource: Resource,
    person: string | undefined,
    item: string,
  ): Promise<Answer | undefined> {
    if (!resource.operations.has(Operations.read)) {
      return undefined;
    }
    const answer = await this.send(person, {
      operation: Operations.read,
      path: this.pathOf(resource, item),
    });
    if (answer.status === Operations.read.status) {
      this.see(person, item, answer);
    }
    return answer;
  }

  private see(person: string | undefined, name: string, answer: Answer): void {
    const item = jsonOfText(bodyTextOf(answer));
    const tag = answer.headers[Header.eTag];
    if (isObject(item)) {
      this.seenByPersonAndItem.set(keyOf(person, name), tag === undefined ? { item } : { item, tag });
    }
  }

  private async remember(step: Step, answer: Answer, body: Json): Promise<void> {
    const { resource, person, item, newName, operation } = step;
    if (newName !== undefined) {
      const id = textAt(body, "id");
      this.idsByName.set(newName, id);
      this.namesById.set(id, newName);
      await this.look(resource, person, newName);
    } else if (item !== undefined && operation.name === Operations.read.name) {
      this.see(person, item, answer);
    } else if (item !== undefined) {
      await this.look(resource, person, item);
    }
  }

  private async failureOfAnswer(step: Step, body: Json): Promise<string | undefined> {
    if (isList(step.expected)) {
      return listFailureOf(step, await this.itemsOf(step, elementsOf(body)), this.namesById);
    }
    return isObject(step.expected) ? itemFailureOf(step.expected, body, this.idsByName) : undefined;
  }

  /** A list may come in pages. All of them belong to it, unless the step asks for one. */
  private async itemsOf(step: Step, first: readonly Json[]): Promise<readonly Json[]> {
    const { offset, limit } = SearchParameter;
    const asksForOnePage = [offset, limit].some((name) => memberOf(step.input, name) !== undefined);
    if (!step.resource.parameters.has(offset) || asksForOnePage) {
      return first;
    }
    const items = [...first];
    let page = first;
    while (page.length > 0) {
      page = await this.pageOf(step, items.length);
      const known = new Set(items.map(textOfJson));
      const fresh = page.filter((item) => !known.has(textOfJson(item)));
      items.push(...fresh);
      if (fresh.length < page.length) {
        return items; // Whoever keeps the items does not know pages.
      }
    }
    return items;
  }

  /** The items from this offset on, or none where the contract limits how far one may go. */
  private async pageOf(step: Step, offset: number): Promise<readonly Json[]> {
    const search = queryOf(step, this.idsByName);
    const from = `${SearchParameter.offset}=${offset}`;
    const answer = await this.send(step.person, {
      operation: Operations.list,
      path: step.resource.path,
      query: search === undefined ? from : `${search}&${from}`,
    });
    return answer.status === Operations.list.status ? elementsOf(jsonOfText(bodyTextOf(answer))) : [];
  }
}

const keyOf = (person: string | undefined, item: string): string => JSON.stringify([person ?? null, item]);
