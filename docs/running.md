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
hexagon: "0.1"        # the version of this project it was checked with
agents: true          # whether agents find it at /mcp; false if missing
```

1. **Everything has its place.** The start finds `weave.yaml`, the hooks and the page by their names, so nobody has to repeat them as arguments. `hooks.ts` or `hooks.js` lies beside the weave file whose hooks it exports as `hooks`. Two parts that use the same weave file share its hooks.
2. **Everything is inside.** No part lies outside the folder, and nothing is installed at the start. Whoever uses npm packages installs them with `npm ci --omit=dev --ignore-scripts` before packing.
3. **Nothing of an environment is inside.** No address, no password and no invented persons. What is missing is an open place, which the start names.
4. **A version never changes.** Another content is another version. Each version ends its `migrations.yaml` with an entry, so that the [way back](store.md#back-to-an-older-version) stays open.

`hexagon` names a version of this project as `major.minor`. A start refuses a package that asks for a newer version than its own, or for another `major`. Before 1.0, another `minor` counts as another `major`.

An application with hooks belongs to the language of its hooks. Without hooks, both builds run it. The Java build refuses a package with `hooks.ts` or `hooks.js`. An application with hooks in Java stays a program of its own, which embeds the starter.

## The image

The image of a build holds the runtime and nothing of an application. None is released yet, so one builds it here first:

```sh
docker build --file node/Dockerfile --tag ghcr.io/de-braighter/hexagon-node:0.1 .
docker build --file java/Dockerfile --tag ghcr.io/de-braighter/hexagon-java:0.1 .
```

Copying the folder into it makes the image of the application:

```dockerfile
FROM ghcr.io/de-braighter/hexagon-node:0.1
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
| `SIGN_IN_ISSUER`, `SIGN_IN_CLIENT`, `SIGN_IN_SECRET`, `SIGN_IN_ROLES` | The provider of the [sign-in](sign-in.md) | nobody can sign in |
| `STOP_SECONDS` | How long calls under way may take when it stops | 20 |
| `LOG_FORMAT` | `text`, or `json` for one object in each line | `text`; `json` in the image |

- `PUBLIC_ADDRESS` takes the place of `SIGN_IN_ADDRESS`, which keeps working. The application answers to this name only, as it does today with a sign-in, so that no other web site can pass for it.
- `DATABASE_URL=memory` says that the data may be lost, also with `LISTEN=all`.
- A secret may lie in a file. `DATABASE_PASSWORD_FILE` and `SIGN_IN_SECRET_FILE` name it.
- A variable that begins with `DATABASE_` or `SIGN_IN_` and is none of these is reported and not read. It is probably misspelled.

The application speaks http. The environment brings https, passes on the header `Host`, and limits the time and the number of connections.

## The life of a process

| Moment | What the application does |
| :--- | :--- |
| Start | Checks the package and the environment, changes the data if a migration asks for it, and only then listens at `PORT` |
| Ready | Answers calls |
| `SIGTERM` | Says that it is no longer ready, takes no new call, ends those under way, closes the database and ends |
| `STOP_SECONDS` are over | Ends in any case. What was not finished has not been answered |

| Exit code | Meaning | Does another try help? |
| ---: | :--- | :--- |
| 0 | It was stopped | |
| 1 | It could not run, such as without its database, or with data that the package does not say how to change | Perhaps, and every reason stands in the log |
| 2 | The package or the variables are wrong | No, and every reason stands in the log |
| 3 | Calls were cut off at the end of `STOP_SECONDS` | |

### How it is

At `HEALTH_PORT`, whatever the name in `Host`. It is a port of its own, so that no path of a contract is taken, and so that it stays inside the environment.

| Path | 200 | 503 |
| :--- | :--- | :--- |
| `/livez` | The process works, also while it migrates | It has to be started again, because it [lost its connections](store.md#when-the-contract-changes) to PostgreSQL and somebody changed the tables meanwhile |
| `/readyz` | It takes calls | It is starting or stopping |

The answer has no details. They stand in the log.

### What it writes

Each event goes to the standard error. As `json`, it is one line with an object that has `time`, `level` and `message`, and with `error` where there is one. Neither secrets nor the content of items are written. The standard output holds the line `listening` with the address and nothing else, for the program that started it.

## Several instances

| The application | Instances |
| :--- | :--- |
| Has PostgreSQL, and neither messages nor a sign-in | As many as you like |
| Has messages or a sign-in | One, since the broker and the sessions live in the process |
| Changes its data in a new version | All instances of the old version stop before the new one starts |

The environment cannot see whether a new version changes the data. So it stops the old version first, unless it knows better.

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

## Limits

- Messages between processes are not part of this page. The broker lives in the process, so an application that waits for messages of another one cannot get them yet.
- Backups, https, and the limits for memory and processor are matters of the environment.
- Hooks are code. An environment that runs applications of strangers has to separate them itself, since a container alone is not enough for that.
