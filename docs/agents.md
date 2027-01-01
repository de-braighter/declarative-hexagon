# Agents

An agent, such as an assistant in a chat or in an editor, can use an application by the [Model Context Protocol](https://modelcontextprotocol.io). The module [`mcp`](../java/mcp) makes a tool of every operation in the contract. There is nothing to declare for it.

```sh
Start example/expenses/weave.yaml --persons example/expenses/persons.yaml --mcp
```

The start says where the tools are, `http://localhost:8080/mcp`, and how an agent acts for one of the invented persons: with the header `Authorization: Bearer KEY.Sam`. Without the header an agent is nobody, and finds what everybody may do. An application with a `main` of its own does the same with one line:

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

## In the name of a person

With a [provider](sign-in.md) for the sign-in, an agent acts for the person who has signed in there. It brings an access token of the provider in the header `Authorization`, and does what this person may do, no more. The client of the agent gets the token by itself: the application answers 401 without one, and names the provider at `/.well-known/oauth-protected-resource/mcp`.

The provider has to know two things about it:

- The client of the agent, with the authorization code flow. Whether a client may register itself is a setting of the provider.
- That the token is for this application. Its audience must be the address of the tools, such as `https://expenses.example/mcp`. In Keycloak, that is a mapper of type *Audience* with this address as *Included Custom Audience* and *Add to access token*.

The roles come from the same claim as at the [sign-in](sign-in.md), so it has to be in the access token too. A token for another application, an ID token, an old one, or one that shows that it belongs to a program and not to a person, are refused, unless the program is [admitted](#in-its-own-name). The token counts at `/mcp` only, and neither the session of a browser nor a token for the [resources](sign-in.md#programs) counts there.

## In its own name

Some work has no person who asks for it: a program that approves small amounts at night, or one that brings in items from elsewhere. Whoever runs the application may admit such a program and say what it may do:

```sh
SIGN_IN_PROGRAMS="approval-robot=LEAD;importer=STAFF,LEAD"
```

Each program stands there by its name at the provider, with the roles of the contract that it has. It gets a token by the client credentials grant, with this application as the audience, and brings it as an agent does. It may also call the [resources](sign-in.md#programs) directly, with a token for them. Then:

- Its roles are the ones named here. What its token says about roles does not count.
- It is named by the name it has at the provider, wherever the application names who acts. Handwritten code gets it as it gets a person.
- A program that is not named stays refused, and so does a token that names two programs. Without the variable, all of them do.
- Taking a program away needs a restart. If the provider gives it no more tokens, the last one counts until it ends.

All this holds for a token that shows that it belongs to a program. One that does not is taken for a person's, see the [limits](#limits).

Let an admitted program get tokens by this grant only. If persons sign in through the same client, their tokens count as theirs, with their own roles.

## The protocol

The version of 2026-07-28, and the versions 2025-11-25 and 2025-06-18 for the clients of today. The server remembers nothing between two requests. A person may do 600 calls in a minute. Where nobody has signed in, everybody together may. A sign-in of your own whose names are not unique has to say who is who by `Person.id()`, or persons with one name share their calls.

## Limits

- The access token has to be a signed JWT with a key that the provider publishes. Some providers give out others, such as Google, and work for the page only.
- A role that is taken away at the provider counts until the token ends. Nobody is asked whether a token was revoked.
- The application does not write down whether a person or an agent in their name has changed something.
- There is no standard sign for a token of a program without a person. The usual ones are known. A program whose token has none of them may do what everybody may who is signed in. So let the provider make tokens for this address only for clients that act for persons or are [admitted](#in-its-own-name), and give no program the roles of the application there.
- There are tools, but no resources, no prompts and no messages from the server.
- A tool changes one item. An [action with several items](store.md#an-action-with-several-items) is no tool; an agent does it with each item.
- Whoever may use a tool may be led by what an agent reads elsewhere. A client should ask its person before a tool changes something, and every tool says whether it does.
