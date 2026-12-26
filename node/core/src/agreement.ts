import type { Description } from "./description.ts";
import type { MessageShape } from "./message-shape.ts";
import { sortedOf } from "./sorted.ts";

/** An application by the name that the problems call it. */
export interface Side {
  readonly name: string;
  readonly description: Description;
}

/** Whether two applications mean the same by the messages between them. */
export interface Agreement {
  /** The addresses that one sends and the other receives. */
  readonly shared: readonly string[];
  /** What a receiver expects and does not get. */
  readonly problems: readonly string[];
}

/**
 * Compares the messages that go between two applications. Each reads its own contracts, and the one that receives
 * a message often holds a copy of the channel, which grows old when the sender changes.
 */
export const agreementOf = (one: Side, other: Side): Agreement => {
  const shared = sortedOf([...sharedOf(one, other), ...sharedOf(other, one)]);
  const problems = [...problemsOf(one, other), ...problemsOf(other, one)];
  return shared.length > 0
    ? { shared, problems }
    : { shared, problems: [`neither ${one.name} nor ${other.name} receives a message that the other sends`] };
};

/** The addresses that one side sends and the other receives. */
const sharedOf = (sender: Side, receiver: Side): readonly string[] =>
  sortedOf(
    receiver.description.needs
      .map((need) => need.address)
      .filter((address) => sender.description.sends.has(address)),
  );

const problemsOf = (sender: Side, receiver: Side): readonly string[] =>
  sharedOf(sender, receiver).flatMap((address) => {
    const carried = sender.description.messages.get(address);
    const expected = receiver.description.messages.get(address);
    return carried === undefined || expected === undefined
      ? []
      : [
          ...missingOf(carried, expected).map(
            (field) =>
              `${receiver.name} requires '${field}' in the message ${address}, and ${sender.name} does not carry it`,
          ),
          ...otherTypesOf(carried, expected).map(
            ({ field, sent, asked }) =>
              `'${field}' in the message ${address} is ${sent} in ${sender.name} and ${asked} in ${receiver.name}`,
          ),
        ];
  });

const missingOf = (carried: MessageShape, expected: MessageShape): readonly string[] =>
  sortedOf(expected.required).filter((field) => !carried.types.has(field));

/** A field that both know, in another type. */
interface OtherType {
  readonly field: string;
  readonly sent: string;
  readonly asked: string;
}

const otherTypesOf = (carried: MessageShape, expected: MessageShape): readonly OtherType[] =>
  sortedOf(expected.types.keys()).flatMap((field) => {
    const sent = carried.types.get(field);
    const asked = expected.types.get(field);
    return sent === undefined || asked === undefined || sent === asked ? [] : [{ field, sent, asked }];
  });
