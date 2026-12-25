# Cases of the sign-in

Every build must sign a person in at a provider of OpenID Connect alike: it must refuse the same providers at its start, and answer the browser and name a failed sign-in in the same way.

`cases.json` names each case and what its provider answers otherwise than one that works. `javaCommit` names the commit of the Java build the answers were first taken from.
`answers.json` holds the answer of the Java build to each case, by its name. [`SignInCasesTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/SignInCasesTest.java) writes it with `-Dconformance.write=true`, for a person to review, and [`SignInCasesNodeTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/SignInCasesNodeTest.java) asks the same of the Node.js build. Both start [the expenses](../../example/expenses/weave.yaml) with a sign-in at [`SignInProvider`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/SignInProvider.java).

## The form of a case

- `document` changes the document at `/.well-known/openid-configuration`, which the start reads: `changes` sets members, and a member set to null is taken away. `text` replaces the whole document, `type` its content type (empty for none) and `status` its status.
- `keys` changes the keys at `/keys`: `list` names each key, one of the provider's own (`published`, `unknown`, `published-ec`) with `changes`, or the JSON of a key as `jwk`. `text` and `status` replace the answer.
- `tokenAnswer` changes the answer of the token endpoint, where `{id_token}` stands for the ID token: `text`, `type` and `status`.
- `idToken` changes the ID token: `header` and `claims` change their members, and `key` names the key that signs it, or `none` for no signature. `text` replaces the whole token. A token is signed by hand, so its header may name another algorithm than the one that signed it.
- `document`, `keys` and `tokenAnswer` may also answer otherwise than with a body: `redirect` answers that status with a `Location` to the same place under `/moved`, after `redirects` hops at the place itself, or to `location`, whose redirect body `stall`s where it says so; `padTo` pads the body with spaces to that many bytes, `silent` answers nothing for longer than both builds wait, and `pieces` with `pauseMilliseconds` sends the body in that many pieces, with that pause between them.
- `back` is the query of the way back from the provider, by default `code=planted-code&state={state}`.
- In every text, `{issuer}` stands for the address of the provider, `{secureIssuer}` for the same address with `https`, which the provider does not speak, `{elsewhere}` for the same provider at another port, `{state}` and `{nonce}` for those that the application gave the provider, and a text that is only `{now}`, `{now+300}` or `{now-3600}` for that time in seconds.

## The form of an answer

- `start` is `started`, or the refusal of the start in its words.
- `leave` is the status and the address to the provider of `/sign-in`, `back` the status and the place of `/sign-in/callback`, and `failure` the line that names a failed sign-in, by the class of Java that found it.
- After a sign-in, `expenses` is the status of `GET /expenses` with the session, and `signOut` the status and the address of the sign-out at the provider.
- `{issuer}`, `{port}` and `{random}` stand for the address of the provider, the port of the application and the random values of the sign-in.

## What both builds answer alike

- Both read the document of the provider and the answer of tokens as strict JSON, as Gson reads them: a member twice, a text after the object or `null` is refused, a list of pairs is an object, and a leading byte-order mark is skipped. Both read only the members the sign-in needs, so a member of another type, such as `subject_types_supported: 1`, changes nothing.
- Both write the address to the provider with the parameters of the endpoint first, those that the sign-in sets taken out, then the sign-in's own in a fixed order. Nimbus wrote them in the order of a hash map before.
- Both read the keys of the provider as Nimbus's `JWKSet.parse` does: a key of a type it does not know is left out, a key with a blank use, an unknown operation, operations against its use, or a point beside its curve refuses them all. Both match a key to a token by its type, use, algorithm, curve, name and `x5t#S256`.
- Both hold a text blank as Java's `String.isBlank` does, and trim it as `String.trim`, so `code=%00` is a code and `error=%E2%80%83` is none.

- Both refuse a key of RSA of fewer than 2048 bits, and an ID token whose header names `crit` or `b64`: a sign-in takes neither, so neither build verifies them (stibe's card of 25 December 2026).
- Both read the times of an ID token as Nimbus does: the seconds as a Java long, times 1000 in 64 bits, so a time past about 9.2e15 seconds wraps around.
- Both call the provider as Java's `HttpURLConnection` does: they wait five seconds for an answer and again for each read of it, they follow 300 to 303 and 307 within one protocol but never 308, at most 19 times, and no `Location` they cannot read. A POST that a 300 to 303 redirects goes again as a GET without its headers, and a redirect to another host or port leaves out `Authorization` and the cookies. They read no body of a redirect they follow, and refuse keys of 1 MiB or more while reading, so a provider cannot fill the memory.
- Both name a failure of the network by Java's words, such as `SSLException` or `Read timed out`.

## Limits

- Java follows a 305 through the proxy that it names, which fetch cannot; Node.js answers the 305 itself. No case holds it.
- Node.js waits five seconds for the connection and the first answer together, where Java waits five for each, and it names a timeout of the connection `Read timed out`, where Java says `Connect timed out`.
- A start refused because the network fails names the failure in Java's words only for a refused connection, a failed TLS handshake and a timeout. A case reaches only the timeout; the other two words were compared by hand.
- The cache of keys is mirrored as Nimbus keeps it, five minutes and two reads in 30 seconds; its refresh ahead of time is not.
