# Packed and run

> **Status:** both builds run packages, and an image of each can be built from the source. A release follows, see the [requirements](#requirements) and [issue 151](https://github.com/de-braighter/declarative-hexagon/issues/151).

**An application is a folder. An image of this project runs any such folder, and every environment that runs containers runs the image.** Whoever builds an application keeps to the first part of this page, and whoever runs one to the second. Neither has to know the other.

## The package

```
shop/
  package.yaml        what this is
  weave.yaml          where the start begins
  hooks.ts            the handwritten hooks of weave.yaml, if it has any
  page/               another page in place of the own one, if there is one
  orders/
    weave.yaml        a part, with its contracts, rules and migrations
    hooks.ts          the hooks of this part
  package.json, package-lock.json, node_modules/     if hooks use npm packages
```

```yaml
# package.yaml
name: shop            # small letters, digits and hyphens
version: "1.5.0"      # of the application
hexagon: "0.2"        # the version of this project it was checked with
agents: true          # whether agents find it at /mcp; false if missing
```

1. **Everything has its place.** The start finds `weave.yaml`, the hooks and the page by their names, so nobody has to repeat them as arguments. `hooks.ts` or `hooks.js` lies beside the weave file whose hooks it exports as `hooks`. In Node.js it may also export [`stores`](../node/README.md#embedding), for items that another system keeps. Two parts that use the same weave file share its hooks.
2. **Everything is inside.** No part lies outside the folder, and nothing is installed at the start. Whoever uses npm packages installs them with `npm ci --omit=dev --ignore-scripts` before packing.
3. **Nothing of an environment is inside.** No address, no password and no invented persons. What is missing is an open place, which the start names.
4. **A version never changes.** Another content is another version. Each version ends its `migrations.yaml` with an entry, so that the [way back](store.md#back-to-an-older-version) stays open.

`hexagon` names a version of this project as `major.minor`. A start refuses a package that asks for a newer version than its own, or for another `major`. Before 1.0, another `minor` counts as another `major`.

An application with hooks belongs to the language of its hooks. Without hooks, both builds run it. The Java build refuses a package with `hooks.ts` or `hooks.js`. An application with hooks in Java stays a program of its own, which embeds the starter.

## The image

The image of a build holds the runtime and nothing of an application. [Each release](releasing.md) publishes both. To try a change of this repository, build them here first:

```sh
docker build --file node/Dockerfile --tag ghcr.io/de-braighter/hexagon-node:0.2 .
docker build --file java/Dockerfile --tag ghcr.io/de-braighter/hexagon-java:0.2 .
```

Copying the folder into it makes the image of the application:

```dockerfile
FROM ghcr.io/de-braighter/hexagon-node:0.2
COPY . /application
```

- The image starts the folder `/application`. Mounting the folder there instead of copying it works as well.
- It runs as a user without rights, and needs no file system that it can write to.
- A build pipeline names the image by its digest, so that the same package always gets the same runtime.

Without a container, `hexagon-run <folder>` of the Node.js build does the same, and so does the class [`Run`](../java/start/src/main/java/cloud/debraighter/hexagon/start/Run.java) of the Java build. The command `hexagon-start` stays for trying a weave file, with arguments and invented persons.

## What the environment sets

Only variables of the environment. The command takes no argument but the folder.

| Variable | Meaning | If missing |
| :--- | :--- | :--- |
| `PORT` | Where the application answers | 8080 |
| `HEALTH_PORT` | Where it says how it is, see [below](#how-it-is) | nowhere; 8081 in the image |
| `LISTEN` | `local` for this machine only, `all` for every address of it | `local`; `all` in the image |
| `PUBLIC_ADDRESS` | Where people reach the application, without a path: `https://shop.example` | needed with `LISTEN=all` |
| `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD` | The [database](store.md) | the data lives in memory; needed with `LISTEN=all` |
| `BROKER_URL`, `BROKER_USER`, `BROKER_PASSWORD` | The [broker](#messages-between-applications) | messages stay in the application |
| `SIGN_IN_ISSUER`, `SIGN_IN_CLIENT`, `SIGN_IN_SECRET`, `SIGN_IN_ROLES` | The provider of the [sign-in](sign-in.md) | nobody can sign in |
| `SIGN_IN_PROGRAMS` | The programs that may act [in their own name](agents.md#in-its-own-name), with their roles | no program may |
| `MAX_REQUEST_BYTES` | How many bytes the body of a request may hold, up to 268435456, which is 256 MiB. The upload of a [file](store.md#files-of-an-item) may hold as much more as its `maxBytes` needs | 1048576, which is 1 MiB |
| `STOP_SECONDS` | How long calls and messages under way may take when it stops | 20 |
| `TIME_ZONE` | Where a day begins, for [actions that are due by themselves](store.md#actions-that-are-due-by-themselves): `Europe/Zurich` | `UTC` |
| `LOG_FORMAT` | `text`, or `json` for one object in each line | `text`; `json` in the image |
| `LOG_CALLS` | `on` to write [every call and every message](#every-call-and-every-message) too. Node.js only | `off` |
| `AUDIT` | `on` to keep [who changed what](#who-changed-what) in the database. Node.js only | `off` |
| `RECORD_CALLS` | `on` to keep [the last calls with their contents](#calls-to-play-again) in the database, for a test. Node.js only | `off` |

- `PUBLIC_ADDRESS` takes the place of `SIGN_IN_ADDRESS`, which keeps working. The application answers to this name only, as it does today with a sign-in, so that no other web site can pass for it.
- `DATABASE_URL=memory` says that the data may be lost, also with `LISTEN=all`.
- The weave file may choose with [`set`](../README.md#applications-as-parts) that a part keeps its data in memory. That holds beside a `DATABASE_URL`, which then keeps the data of the other parts only.
- A secret may lie in a file. `DATABASE_PASSWORD_FILE`, `BROKER_PASSWORD_FILE` and `SIGN_IN_SECRET_FILE` name it.
- A variable that begins with `DATABASE_`, `BROKER_` or `SIGN_IN_` and is none of these is reported and not read. It is probably misspelled.

- A request larger than `MAX_REQUEST_BYTES` gets 413, also at `/mcp`. A request lies in memory as a whole, and several times while it is worked on, so the memory of the machine sets the limit. Whatever stands before the application has a limit of its own, and so has a broker for a message, which NATS sets to 1 MiB.

The application speaks http. The environment brings https, passes on the header `Host`, and limits the time and the number of connections.

## The life of a process

| Moment | What the application does |
| :--- | :--- |
| Start | Checks the package and the environment, changes the data if a migration asks for it, and only then listens at `PORT` |
| Ready | Answers calls |
| `SIGTERM` | Says that it is no longer ready, takes no new call and no new message, ends those under way, closes the database and ends |
| `STOP_SECONDS` are over | Ends in any case. What was not finished has not been answered |

| Exit code | Meaning | Does another try help? |
| ---: | :--- | :--- |
| 0 | It was stopped | |
| 1 | It could not run, such as without its database or its broker, or with data that the package does not say how to change | Perhaps, and every reason stands in the log |
| 2 | The package or the variables are wrong | No, and every reason stands in the log |
| 3 | Calls or messages were cut off at the end of `STOP_SECONDS` | |

### How it is

At `HEALTH_PORT`, whatever the name in `Host`. It is a port of its own, so that no path of a contract is taken, and so that it stays inside the environment.

| Path | 200 | 503 |
| :--- | :--- | :--- |
| `/livez` | The process works, also while it migrates | It has to be started again, because it [lost its connections](store.md#when-the-contract-changes) to PostgreSQL and somebody changed the tables meanwhile |
| `/readyz` | It takes calls | It is starting or stopping |

The answer has no details. They stand in the log.

### What it writes

Each event goes to the standard error. As `json`, it is one line with an object that has `time`, `level` and `message`, and with `error` where there is one. Neither secrets nor the content of items are written. The standard output holds the line `listening` with the address and nothing else, for the program that started it.

#### Every call and every message

With `LOG_CALLS=on`, the log also holds what the application does. In JSON such a line has these members beside `time`, `level` and `message`:

| `event` | When | Members |
| :--- | :--- | :--- |
| `call` | A request is answered | `callId`, `method`, `path`, `status`, `milliseconds`, and `operation` for an agent |
| `sent` | A change is stored, and its message with it | `callId`, `messageId`, `channel`, `part` |
| `received` | A receiver has had a message | `callId`, `messageId`, `channel`, `part`, `receiver`, `reception`, `milliseconds` |

- **Follow a call:** everything that a call causes carries its id in `callId`, also an error. A message has an id in `messageId`. Its receiver works on it as a call of its own, so `messageId` leads from one call to the next, also into another application. In `text`, the lines have no id of a call.
- **What is not there:** no person, no content of a request, an item or a message, and nothing that follows a question mark. `path` is the one of the contract, such as `/loans/{id}`. Only a path that no contract has stands there as it was called.
- **An agent** comes by `/mcp`. `operation` then names what it has called, and `status` is the one of that operation. Where the tool itself has refused the arguments, no operation was reached and none is named.
- **`reception`** is `done`, `again` for a message that comes again after a pause, `set aside`, or `lost` where nobody keeps it.
- **The files of a page** below `/ui` are left out, unless one is refused, and so is the health.

A program that embeds the application hears the same by the option `hears` of `hexagonOf`.

### What it keeps for those who run it

Both of these lie in the database of the application, and nothing of them stands in the log. An application without a database keeps neither, and says so at its start. Each part has its tables in its own schema. Whoever runs the application may read the rows and take them out.

#### Who changed what

With `AUDIT=on`, each change of an item leaves an entry in `__hexagon_audit`. It is stored in the transaction of the change, so there is neither a change without its entry nor an entry without its change. The column `entry` is JSON:

| Member | Meaning |
| :--- | :--- |
| `id`, `at` | The id of the entry, and when it happened, in UTC |
| `kind` | `create`, `update` or `delete`. An action, such as `approve`, is an update |
| `part`, `resource`, `itemId` | Which item. `part` is empty for the application itself, and `resource` is the path inside of the part |
| `properties` | The names of what holds something else now, without any value |
| `person` | The `id` and the `name` of whoever is signed in. It is missing where nobody is, and where a message caused the change |
| `callId`, `operation` | The call as the log names it, and what was called, such as `POST /loans/{id}/approve`, or the receiver of a message, such as `/pickups create` |

- **It grows without end**, so whoever turns it on has to take the entries out. The application itself could change them. An audit that nobody can change needs a copy elsewhere.
- **Two changes of one item at the same moment** may each name a property of the other.
- **Reading leaves no entry.**
- **A store that a module brings** has no part in the transaction. Its entry follows the change.

What the people of the application may read is no audit but the [history of an item](store.md#the-history-of-an-item), which each resource can have in both builds.

A program that embeds the application takes the entries by the option `audit` of `hexagonOf`. `playedScenariosOf` has the same option, so that scenarios run as the application does.

#### Calls to play again

With `RECORD_CALLS=on`, `__hexagon_recordings` keeps the last 200 calls that went well and the last 200 that did not, whole: what was sent, the person with their roles, the items as the call found them, and the answer. So somebody can play a call again elsewhere and look for its mistake.

**It holds everything that people type, so it is for a test with invented data.** Only values that the contract calls `writeOnly`, or `format: password`, are replaced by `hidden`. A call that takes more than 256 KiB leaves only its operation and its status, with `isCut`. The recording is written after the answer, so one may be missing after a crash.

## Several instances

| The application | Instances |
| :--- | :--- |
| Has PostgreSQL and no sign-in | As many as you like, also with [messages](#messages-between-applications) |
| Has a sign-in | One, since the sessions live in the process |
| Changes its data in a new version | All instances of the old version stop before the new one starts |

The environment cannot see whether a new version changes the data. So it stops the old version first, unless it knows better.

## Messages between applications

Two applications that run apart talk through a broker, which `BROKER_URL` names. It is [NATS](https://nats.io) with JetStream, so that messages are kept: `nats://broker.example:4222`, or `tls://` where the connection is encrypted. Several servers of one cluster stand there with commas between them. A certificate of an authority of your own has to be [trusted](#a-broker-with-a-certificate-of-your-own). Nothing changes in the files of an application: `receive` and `send` say what its messages do, wherever they come from.

An application may rely on this:

1. **A change and its message belong together.** The message is stored beside the item, in the same transaction, and goes to the broker from there. If the broker is away, calls still work, and the message goes out later.
2. **A message has its effect once**, however often it arrives. The receiver notes its id in the transaction of the change, and forgets it after 30 days.
3. **The order is kept** for the messages of one part of an application on one channel, also with several instances. Between two channels there is no order.
4. **Another try, then aside.** A message that cannot be handled comes again after 1, 5, 15, 30 and 60 seconds and holds back the next ones of its channel. After the sixth try it is [set aside](store.md#messages-beside-the-items), and so is one that breaks its channel, at once.
5. **Each message goes to one instance** of an application, and to every application that receives the channel.

These rules hold inside of one application too, as long as its data lasts. Without a broker outside, its messages reach its own parts only. With data in memory, a message that cannot be handled is lost, and the log says so.

The environment has these duties:

- **It creates the streams**, since it decides how long and how often messages are kept. The start looks for a stream for each channel and ends with 1 if one is missing. `nats stream add shop --subjects "order.*,parcel.*"` is enough to try it.
- **It allows the application** to publish on its channels, to receive from them, and to find streams and create consumers in JetStream. The name of a consumer begins with the name of the application in `package.yaml`.
- **It keeps names apart.** Two applications of one name share their messages, as instances of one application do. So a test and a production environment have a broker or an account each.
- **It removes the consumers** of an application or a receiver that is gone for good. Nothing tells the broker that it will not come back.

A receiver that starts for the first time gets the messages from then on, and not those that the stream already holds. A message of an application that does not use this project is taken as well, if it is an object of JSON. The header `Nats-Msg-Id` should name its id.

An application that receives a message often carries a copy of the sender's channel. Whether the copy still fits is a question for the build, before anything is shipped:

```sh
hexagon-start --weave orders/weave.yaml --fits parcels/weave.yaml   # Node.js
Start --fits orders/weave.yaml parcels/weave.yaml                   # Java
```

It reads the files of both and compares every message that one sends and the other receives. What a receiver requires has to be carried, in the same type. The command ends with 1 if something does not fit, or if no message goes between the two. An application may also point to the contract of the sender instead of copying it, as the [desk](../example/desk/asyncapi.yaml) does.

The address of a channel becomes a subject of NATS, so it consists of words with dots between them, without spaces, `*` and `>`. A message that a weave file [hides](../README.md) stays in the process and needs no stream.

`BROKER_URL` needs a `DATABASE_URL` that keeps the data. The commands `hexagon-start` and `Start` do not read it: they are for trying one application.

### A broker with a certificate of your own

With `tls://`, an application accepts a broker only if a known authority has issued its certificate for the name in `BROKER_URL`. Nothing switches that off. The runtime of each build is told about an authority of your own:

| Build | Variable |
| :--- | :--- |
| Node.js | `NODE_EXTRA_CA_CERTS=/secrets/authority.pem`, beside the authorities that Node.js knows |
| Java | `JAVA_TOOL_OPTIONS=-Djavax.net.ssl.trustStore=/secrets/authority.p12 -Djavax.net.ssl.trustStorePassword=…`, in place of those that Java knows |

A provider of a sign-in is trusted in the same way, so the store for Java then needs the authority of that one too. A broker that is not trusted, or that refuses the password, ends the start with 1, and the log names the reason.

## In Kubernetes

Nothing here is special to Kubernetes. This is how the rules look there:

```yaml
apiVersion: apps/v1
kind: Deployment
metadata: { name: shop }
spec:
  replicas: 1
  strategy: { type: Recreate }            # the old version stops first
  selector: { matchLabels: { app: shop } }
  template:
    metadata: { labels: { app: shop } }
    spec:
      terminationGracePeriodSeconds: 30   # more than STOP_SECONDS and preStop together
      containers:
        - name: shop
          image: registry.example/shop:1.5.0
          env:
            - { name: PUBLIC_ADDRESS, value: "https://shop.example" }
            - { name: DATABASE_URL, value: "jdbc:postgresql://db.example/shop" }
            - { name: DATABASE_USER, value: shop }
            - name: DATABASE_PASSWORD
              valueFrom: { secretKeyRef: { name: shop, key: database-password } }
          ports: [ { name: http, containerPort: 8080 }, { name: health, containerPort: 8081 } ]
          startupProbe: { httpGet: { path: /readyz, port: health }, periodSeconds: 2, failureThreshold: 300 }
          readinessProbe: { httpGet: { path: /readyz, port: health } }
          livenessProbe: { httpGet: { path: /livez, port: health } }
          lifecycle: { preStop: { sleep: { seconds: 5 } } }   # until no new calls arrive
          securityContext: { runAsNonRoot: true, readOnlyRootFilesystem: true, allowPrivilegeEscalation: false }
```

The startup probe gives a migration ten minutes here. Whoever has a lot of data gives it more.

## Requirements

The cases of [`conformance/running/`](../conformance/running/README.md) hold what both builds answer alike for `package.yaml` and the variables. The state is that of 26 December 2026.

| | Requirement | Java | Node.js |
| :--- | :--- | :--- | :--- |
| P1 | Reads `package.yaml`, by [its schema](../schema/package.schema.json) | yes | yes |
| P2 | Starts a folder, and finds hooks and page by their place | yes, without hooks | yes |
| P3 | Refuses a package for another version | yes | yes |
| R1 | Reads the port from the environment | yes | yes |
| R2 | Listens on every address when told to, and then needs `PUBLIC_ADDRESS` | yes | yes |
| R3 | Reads the database and the sign-in from the environment | yes | yes |
| R4 | Reads secrets from files | yes | yes |
| R5 | Listens only when the data is ready | yes | yes |
| R6 | Answers `/livez` and `/readyz` | yes | yes |
| R7 | Ends the calls under way when it stops | yes | yes |
| R8 | Uses the exit codes | yes | yes |
| R9 | Writes one line for each event, as JSON when told to | yes | yes |
| R10 | Has an image, built from the source | [yes](../java/Dockerfile) | [yes](../node/Dockerfile) |
| R11 | Releases the image and its packages with a version | no | no |
| R12 | Sends and receives messages through NATS | yes | yes |

## Limits

- Backups, https, and the limits for memory and processor are matters of the environment.
- Hooks are code. An environment that runs applications of strangers has to separate them itself, since a container alone is not enough for that.
