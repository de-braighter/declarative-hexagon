# Agents

An agent, such as an assistant in a chat or in an editor, can use an application by the [Model Context Protocol](https://modelcontextprotocol.io). The module [`mcp`](../java/mcp) makes a tool of every operation in the contract. There is nothing to declare for it.

```sh
Start example/expenses/weave.yaml --persons example/expenses/persons.yaml --mcp
```

The start says where the tools are, `http://localhost:8080/mcp`, and how an agent acts for one of the invented persons: with the header `Authorization: Bearer KEY.Sam`. An application with a `main` of its own does the same with one line:

```java
registry.with(McpDoor.aspect())
```

## The tools

| Operation | Tool | Arguments |
| :--- | :--- | :--- |
| `GET /expenses` | `expenses_list` | the parameters of the list |
| `POST /expenses` | `expenses_create` | `values` |
| `GET /expenses/{id}` | `expenses_read` | `id` |
| `PUT /expenses/{id}` | `expenses_update` | `id`, `values` |
| `DELETE /expenses/{id}` | `expenses_delete` | `id` |
| `POST /expenses/{id}/approve` | `expenses_approve` | `id`, and `values` if the action takes any |

What an agent reads about a tool is the `summary` and the `description` of the operation. The states in which an action is possible come from the weave file. A list says that what has no tool does not exist or is not allowed, and a creation says it if nothing deletes the item again. The schema of the arguments is the one of the contract, without the properties that a caller cannot set.

Where the contract asks for the [version of an item](../README.md#changes-by-several-people), the tool asks for a `version` too, and reading the item answers it. So an agent cannot save over a change that it has not seen.

## The same promises

A tool is another way into the same hexagon. The contract, the roles, the rules and the hooks hold as they do for everybody else. An agent finds only the tools that its person may use, and what a [composition hides](../README.md#applications-as-parts) it does not find at all. A refusal says which value is wrong, so that the agent can correct it. The [scenarios](scenarios.md) of the examples run by the tools as well.

## The protocol

The version of 2026-07-28, and the versions 2025-11-25 and 2025-06-18 for the clients of today. The server remembers nothing between two requests. A person may do 600 calls in a minute. Where nobody has signed in, everybody together may.

## Limits

- With a [provider](sign-in.md) for the sign-in, `--mcp` does not start yet.
- There are tools, but no resources, no prompts and no messages from the server.
- A tool changes one item. There is no call that changes several of them together.
- Whoever may use a tool may be led by what an agent reads elsewhere. A client should ask its person before a tool changes something, and every tool says whether it does.
