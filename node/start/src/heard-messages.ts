import type { MessageWitness, Outcome } from "@de-braighter/hexagon-messages";
import { asCall, callUnderWay } from "./calls-under-way.ts";
import { EventKind, type Hears, Reception } from "./events.ts";

/** Tells of each message that a part sends or receives. */
export const heardMessagesOf = (part: string, hears: Hears): MessageWitness => ({
  sent: ({ id, channel }) => {
    const callId = callUnderWay()?.id;
    hears({
      event: EventKind.sent,
      ...(callId === undefined ? {} : { callId }),
      messageId: id,
      channel,
      part,
    });
  },
  receiverOf: (receiver, receive) => (delivery) =>
    asCall(async ({ id }) => {
      const begin = performance.now();
      const tell = (reception: Reception): void =>
        hears({
          event: EventKind.received,
          callId: id,
          messageId: delivery.id,
          channel: delivery.channel,
          part,
          receiver,
          reception,
          milliseconds: Math.round(performance.now() - begin),
        });
      try {
        const outcome = await receive(delivery);
        tell(receptionOf(outcome));
        return outcome;
      } catch (problem) {
        tell(Reception.lost);
        throw problem;
      }
    }, receiver),
});

const receptionOf = ({ againAfterMilliseconds, isSetAside }: Outcome): Reception => {
  if (isSetAside === true) {
    return Reception.setAside;
  }
  return againAfterMilliseconds === undefined ? Reception.done : Reception.again;
};
