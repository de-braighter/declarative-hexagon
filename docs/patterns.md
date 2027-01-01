# Beyond CRUD

Status: both patterns are implemented in Java and shown by the examples [library](../example/library), [desk](../example/desk) and [master data](../example/masterdata). The [concept](concept.md#the-proof-in-numbers) compares them with the same applications written the usual way.

CRUD is only the most obvious case. The same four steps apply wherever something repeats: find the abstraction, write the skeleton with defaults, open hooks, and configure where it is needed. The flow in every part stays the same: before, apply, after. Two patterns are next in line.

## An action on an existing item

Approve, cancel, ship. Almost every business operation has the same shape: load the item, check that the action is allowed now, change it, and save it. Today this is written again for every action, together with its tests.

![An action on an existing item: the default of the use case is load, check, change, save](pattern-action.svg)

| Step | For actions |
| :--- | :--- |
| Abstraction | The contract already names the action: `POST /contracts/{id}/approve`. |
| Skeleton | Load, check the state, change the state, save. Once for all actions. |
| Hooks | Only the rule that is really special, such as `noOpenInvoices`. |
| Configuration | From which states the action is allowed, where it leads and where its input is stored. |
| Tests | Allowed transitions succeed, all others are rejected. For every action. |

An action may take more than the id, such as the reason for a refusal. The contract says so with a request body, and the weave file says which read-only property keeps it: `decline: { from: open, to: declined, set: { note: reason } }`. A hook reads the input from `call.arguments()`. If a caller leaves out an optional input, the property is empty afterwards. An input that nothing uses is a mistake and is reported at the start.

A condition beside the state needs no code either. A rule before the action sees the stored item and the input, see [rules](rules.md#a-rule-before-an-action).

The change is written only if the item is still in the state the action has found. So of two people who accept and decline at the same time, one gets the answer 409.

One call can do the action with [several items](store.md#an-action-with-several-items), all of them or none.

## Events

Two things repeat here. A message drives the same use case that a call drives. And after a change, a message goes out. Both are adapters around an unchanged use case, which shows that driving and driven do not depend on REST or on a store. The messages are declared in plain AsyncAPI, the way the calls are declared in OpenAPI.

![Events: a second driving adapter and a second driven adapter around the same use case](pattern-events.svg)

| Step | For events |
| :--- | :--- |
| Abstraction | AsyncAPI already names the messages and their schemas. |
| Skeleton | One delegate for messages on both sides: as a driving adapter it receives a message and calls the use case, as a driven adapter it sends after the change is stored. |
| Hooks | The same points as everywhere: before and after, in every part. |
| Configuration | Which message triggers which operation, and which operation emits which event. |
| Tests | A message has the same effect as the call, and every declared event goes out exactly once. |
