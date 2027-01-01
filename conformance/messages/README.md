# Cases of messages

Every build must handle the same messages to a woven resource alike: what a received message stores, what a refused one leaves, and what a sent one carries.

`cases.json` names each case, the weave file it starts, from the root of the repository, and its steps in order. `javaCommit` names the commit of the Java build the answers were taken from.
`answers/<name>.json` holds, for each step, the status and the raw body of a request, every message published on each channel meanwhile, as its JSON text, and what a receiver could not handle, in the broker's words.

## The form of a step

- `publish` names a channel and `payload` the message that the test publishes on its broker. The step ends once every receiver has had it.
- `request` holds `method`, `path` and optionally `body`, a text, as in the [cases of HTTP](../http/README.md).
- `{n}` in a path, a body or a payload stands for the id of the n-th item that a request created, counted from 0. In a recorded answer each such id is written as `{n}` too, and an id that the build chose for anything else as `{chosen}`.
- `"words": false` compares only the channels of each failure, up to the words of the problem, and leaves out the body of an answer from 400 on. Two validators of JSON Schema word a mistake differently, and Java names a broken key of its store in the words of H2.
- Each case starts the application anew, on a broker of its own, so it begins with an empty store.

## What the cases hold

The fixture `fixtures/tickets/` declares a resource with actions: one that sends on a channel that an approval can break, one that a message starts, and an update that sends on a channel that an action's write would break if it counted as an update.
The fixture `fixtures/notes/` declares one resource that receives create, update and delete by messages and sends on two channels: one that names less than the item, and one that asks for a tag that the item need not have.
The cases hold what a received create keeps (the id of the message, no unknown and no read-only member), payloads that break their schema, an update and a delete of an unknown or missing id, a second create of one id, a decimal, what a sent message carries, a create, an update and a delete whose message would break its channel, by a request and by a message, and a refused request.

## Messages that are kept

`kept.json` holds the cases of messages that are kept beside the items, on a PostgreSQL. They run `fixtures/parcels/`, where an order asks for a parcel and the parcel confirms the order. Parcels that are sent, one or several in one call, leave a receipt each. Each step is one of these:

- `request` calls the application, which has to answer `status`.
- `kept` puts a message into the outbox, as an earlier change would have, with the number of its `attempts` so far.
- `now` names what a path answers at once, each item as its article and status, and `soon` what it answers before long.
- `waiting` counts the messages of a channel in the outbox before long, and `tried` the tries of one message. `due` makes every waiting message due now, so that no case waits for a long pause.
- `setAside` names the messages set aside before long, each as its receiver and its id.
- `withoutOutbox` removes the table, so that a message cannot be kept.

`fixtures/apart/` holds two packages, `orders` and `parcels`, that do the same as two applications, through NATS. `orders` also hides a channel, which stays in its process. [`ApartTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/ApartTest.java) runs them in all four pairs of the builds, on a PostgreSQL in `POSTGRES_URL` and a NATS with JetStream in `NATS_URL`.

`secured/make.sh` fills a folder for a NATS that asks for a password and speaks TLS with a certificate of an authority of its own. [`SecuredBrokerTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/SecuredBrokerTest.java) runs the same packages there, if the broker runs in the folder that `NATS_SECURED` names, and shows that a wrong password and a certificate that is not trusted end the start.

`names.json` holds the names under which NATS remembers a receiver, and the addresses that it can carry.

## Answers that the cases settled

- A receiver that fails leaves the sender alone: its failure is the channel and the words of the problem, and the change of the sender stays stored.
- A received delete takes the id as Jackson's `asText` gives it, so a payload without an id asks for the item with the empty id, and fails as not found.
- A message is checked before the store writes, from the item that the call is about to write, or for a delete from the item it removes, and goes out after the write. A message that would break its channel's schema ends the call with 400, stores nothing and sends nothing; a received message that would make such a write fails alike (#105). Before, both builds stored the change and still answered 400.
- The use cases that the builds bring check before the write: create, update, delete and an action. A use case written by hand must call `checkBeforeWrite` of its call itself; one that does not stores first and still answers 400.
- An action checks and sends only on the channel of the action, named in its case: `markDone` is not `markdone`. Its state and its item are judged first, so a wrong state answers 409 and an unknown item 404 before its message is checked. It writes its item through the store as an update, but no update of the contract, so the channel of the update is neither checked nor sent on.
- A received message that names an action calls it on the item of the payload's id, as a delete does. In the wrong state or for an unknown item it fails for its receiver, in the words of the action's problem. An action that a message calls sends as one that a request calls, and a message that it would break fails for the receiver and keeps the state.
- What the store sets itself is not seen by the check before the write, only by the check before the send. The stores of the builds set one kind of property, the consecutive numbers of an item. The check before the write therefore sees a number that stands in for the one to come, in the form that the item will show. A later store that sets another property must do the same, or refuse at the start a channel whose schema names it (#105).

## What the cases leave out

- Two receivers of one channel in one application, a channel whose schema names no properties, and a read-only flag written as a text are not yet pinned by a shared case.
- A broker that goes away and comes back.

## Who reads them

- Java: [`MessageCasesTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/MessageCasesTest.java). With `-Dconformance.write=true` it writes the answers from the Java build, for a person to review before they are committed.
- Node.js: [`MessageCasesNodeTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/MessageCasesNodeTest.java) starts the Node.js build through `NodeProcess` with `--broker stdio`, joins it to the test's broker by [`NodeBroker`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/NodeBroker.java), and compares its answers with the same files.
- The kept messages: [`KeptMessagesTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/KeptMessagesTest.java) and [`kept-messages.test.ts`](../../node/start/test/kept-messages.test.ts).

## The broker of a test

A process started with `--broker stdio` reaches the broker of the test that started it, one JSON object per line, as `node/messages/src/stdio-lines.ts` names the members:

- Before the line that names its address, the process writes `{"subscribe": channel}` for each receiver.
- To publish, it writes `{"publish": channel, "number": n, "payload": …}` and waits for `{"published": n}`, which the test writes once its broker has delivered the message.
- The test delivers by `{"deliver": n, "subscription": i, "payload": …}`, where `i` counts the subscriptions from 0, and the process answers `{"delivered": n, "failure": null}` or the words of the problem.

So the test's broker sees the Node.js build as it sees the Java build in its own process.
A line that is neither kind is named on the errors and skipped. Every failure of the bridge itself begins with the words of `NodeBroker.BRIDGE`, and a case never takes one for a failure of a build.
