# Signing in

The contract says [who may do what](../README.md#who-may-do-what). Who somebody is, a provider of OpenID Connect knows: Keycloak, Entra ID, Google and many others. The module [`security`](../java/security) connects the two. The application itself never sees a password.

## Connecting a provider

Register the application at the provider as a confidential client for the authorization code flow, with these addresses:

| | |
| :--- | :--- |
| Way back after the sign-in | `https://expenses.example/sign-in/callback` |
| Way back after signing out | `https://expenses.example/ui/` |

Then start it with these values in the environment. They belong to the place where the application runs, so none of them stands in its files. One that is missing stops the start.

| Variable | Meaning |
| :--- | :--- |
| `SIGN_IN_ISSUER` | The address of the provider, as it calls itself |
| `SIGN_IN_CLIENT`, `SIGN_IN_SECRET` | The name of the application at the provider, and what proves it |
| `SIGN_IN_ROLES` | The claim of the ID token that holds the roles, such as `roles` or `realm_access.roles` |
| `SIGN_IN_ADDRESS` | Where people reach the application, without a path: `https://expenses.example` |

```sh
Start example/expenses/weave.yaml
```

The names of the roles are the ones in the contract. Many providers put them into the ID token only when they are told to. In Keycloak, that is a mapper of type *User Realm Role* with *Add to ID token*.

An application with a `main` of its own does the same with one line:

```java
registry.signIn(new OpenIdSignIn(Provider.of(System.getenv())))
```

An application that is [made of parts](../README.md#applications-as-parts) has one sign-in for all of them. It belongs to the registry of the whole application, and each part decides by the roles of its own contract.

## What it does

- The authorization code flow with PKCE, state and nonce, by the [SDK of Connect2id](https://connect2id.com/products/nimbus-oauth-openid-connect-sdk). Only signatures that the provider alone can make are accepted.
- The browser gets the number of a session in a cookie that no script can read, and never a token. What a sign-in needs until the person comes back, the browser keeps too, encrypted. Over https the cookie is bound to this one host.
- A session ends after ten hours, and after one hour without a request. The number changes at every sign-in.
- Signing out ends the session here and leads to the provider, to end it there too.
- The server answers only to the name in `SIGN_IN_ADDRESS`, and a change has to come from a page of this address.

## Programs

A program calls the application without a page and without a session. It brings an access token of the same provider in the header `Authorization`, as `Bearer` and the token:

```sh
curl https://expenses.example/expenses --header "Authorization: Bearer $TOKEN"
```

- **For a person or as itself.** A token that a person has allowed acts for this person. One that a program got for itself, with the grant *client credentials*, acts as the program: its `sub` is who it is, so a rule that asks for two different persons takes it for one of them.
- **The token is for this application.** Its audience must be the address in `SIGN_IN_ADDRESS`, such as `https://expenses.example`, without a slash at the end. In Keycloak, that is a mapper of type *Audience* with this address as *Included Custom Audience* and *Add to access token*.
- **The roles** come from the claim in `SIGN_IN_ROLES`, so it has to be in the access token too. Without a role, a program may do what everybody may who is signed in. So let the provider make tokens for this address only for the programs that you mean.
- **The token counts before a session.** A wrong one answers 401 with `WWW-Authenticate: Bearer`, also where a session would have been enough, and 503 says that the keys of the provider cannot be read.
- **The door of agents stays apart.** A token for the application does not count at `/mcp`, and one for `/mcp` counts nowhere else. A program cannot act as itself there, see [agents](agents.md#in-the-name-of-a-person).

With the invented persons of a start, `Bearer`, the key, a dot and the name of a person take the place of the token.

## Behind a proxy

The server listens on its own machine and speaks http. A proxy on the same machine brings https, and must pass on the header `Host`. It should also limit the time and the number of the connections, because this server does not. Headers such as `X-Forwarded-Host` are not used, so nobody can lie with them.

## Limits

- Sessions live in the memory of the process. A restart ends them, and two instances do not share them.
- A role that is taken away at the provider counts until the session ends.
- The access token has to be a signed JWT with a key that the provider publishes. Nobody is asked whether it was revoked, so it counts until it ends.
- Who may see which item is a rule of the application.
- In a [Spring Boot application](spring.md#who-may-do-what), Spring Security takes this place.
