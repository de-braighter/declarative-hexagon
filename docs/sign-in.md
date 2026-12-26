# Signing in

The contract says [who may do what](../README.md#who-may-do-what). Who somebody is, a provider of OpenID Connect knows: Keycloak, Entra ID, Google and many others. The module [`security`](../java/security) connects the two. The application itself never sees a password.

## Connecting a provider

Register the application at the provider as a confidential client for the authorization code flow, with these addresses:

| | |
| :--- | :--- |
| Way back after the sign-in | `https://expenses.example/sign-in/callback` |
| Way back after signing out | `https://expenses.example/ui/` |

Then start it with these values in the environment. They belong to the place where the application runs, so none of them stands in its files. One that is missing stops the start, except the last, which nobody has to set.

| Variable | Meaning |
| :--- | :--- |
| `SIGN_IN_ISSUER` | The address of the provider, as it calls itself |
| `SIGN_IN_CLIENT`, `SIGN_IN_SECRET` | The name of the application at the provider, and what proves it |
| `SIGN_IN_ROLES` | The claim of the ID token that holds the roles, such as `roles` or `realm_access.roles` |
| `SIGN_IN_ADDRESS` | Where people reach the application, without a path: `https://expenses.example` |
| `SIGN_IN_PROGRAMS` | The programs that may act [in their own name](agents.md#in-its-own-name), each with its roles: `approval-robot=LEAD`. Without it, none may |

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

## Behind a proxy

The server listens on its own machine and speaks http. A proxy on the same machine brings https, and must pass on the header `Host`. It should also limit the time and the number of the connections, because this server does not. Headers such as `X-Forwarded-Host` are not used, so nobody can lie with them.

## Limits

- Sessions live in the memory of the process. A restart ends them, and two instances do not share them.
- A role that is taken away at the provider counts until the session ends.
- A page needs a session. A token counts for [agents](agents.md#in-the-name-of-a-person) only.
- Who may see which item is a rule of the application.
- In a [Spring Boot application](spring.md#who-may-do-what), Spring Security takes this place.
