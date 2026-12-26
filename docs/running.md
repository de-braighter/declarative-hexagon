# Packed and run

> **Status:** a proposal for [issue 151](https://github.com/de-braighter/declarative-hexagon/issues/151). Little of it is built, the [table of requirements](#requirements) says what. Until then, the [store](store.md) and the [sign-in](sign-in.md) describe what an application can be told today.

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

1. **Everything has its place.** The start finds `weave.yaml`, the hooks and the page by their names, so nobody has to repeat them as arguments. `hooks.ts` or `hooks.js` lies beside the weave file whose hooks it exports as `hooks`. Two parts that use the same weave file share its hooks.
2. **Everything is inside.** No file refers to one outside the folder, and nothing is installed at the start. Whoever uses npm packages installs them with `npm ci --omit=dev --ignore-scripts` before packing.
3. **Nothing of an environment is inside.** No address, no password and no invented persons. What is missing is an open place, which the start names.
4. **A version never changes.** Another content is another version. Each version ends its `migrations.yaml` with an entry, so that the [way back](store.md#back-to-an-older-version) stays open.

`hexagon` names a version of this project as `major.minor`. A start refuses a package that asks for a newer version than its own, or for another `major`. Before 1.0, another `minor` counts as another `major`.

An application with hooks belongs to the language of its hooks. Without hooks, every build runs it. An application with hooks in Java stays a program of its own, which embeds the starter.

## The image

Each build has an image that holds the runtime and nothing of an application. Copying the folder into it makes the image of the application:

```dockerfile
FROM ghcr.io/de-braighter/hexagon-node:0.2
COPY . /application
```

- The image starts the folder `/application`. Mounting the folder there instead of copying it works as well.
- It runs as a user without rights, and needs no file system that it can write to.
- A build pipeline names the image by its digest, so that the same package always gets the same runtime.

Without a container, `hexagon-start <folder>` does the same.

## What the environment sets

Only variables of the environment. The arguments of the command remain for trying things out.

| Variable | Meaning | If missing |
| :--- | :--- | :--- |
| `PORT` | Where the application answers | 8080 |
| `HEALTH_PORT` | Where it says how it is, see [below](#how-it-is) | nowhere; 8081 in the image |
| `LISTEN` | `local` for this machine only, `all` for every address of it | `local`; `all` in the image |
| `PUBLIC_ADDRESS` | Where people reach the application, without a path: `https://shop.example` | needed with `LISTEN=all` |
| `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD` | The [database](store.md) | the data lives in memory; needed with `LISTEN=all` |
| `SIGN_IN_ISSUER`, `SIGN_IN_CLIENT`, `SIGN_IN_SECRET`, `SIGN_IN_ROLES` | The provider of the [sign-in](sign-in.md) | nobody can sign in |
| `STOP_SECONDS` | How long calls under way may take when it stops | 20 |

- `PUBLIC_ADDRESS` takes the place of `SIGN_IN_ADDRESS`, which keeps working. The application answers to this name only, as it does today with a sign-in, so that no other web site can pass for it.
- `DATABASE_URL=memory` says that the data may be lost, also with `LISTEN=all`.
- A secret may lie in a file. `DATABASE_PASSWORD_FILE` and `SIGN_IN_SECRET_FILE` name it.
- A variable with one of these beginnings that the start does not know is reported, because it is probably misspelled.

The application speaks http. The environment brings https, passes on the header `Host`, and limits the time and the number of connections.

## The life of a process

| Moment | What the application does |
| :--- | :--- |
| Start | Checks the package and the environment, changes the data if a migration asks for it, and only then listens at `PORT` |
| Ready | Answers calls |
| `SIGTERM` | Says that it is no longer ready, ends the calls under way, closes the database and ends |
| `STOP_SECONDS` are over | Ends in any case. What was not finished has not been answered |

| Exit code | Meaning | Does another try help? |
| ---: | :--- | :--- |
| 0 | It was stopped | |
| 1 | It could not run, such as without its database | Perhaps |
| 2 | The package, the variables or the arguments are wrong, or the package does not say how to change the data | No, and every reason stands in the log |
| 3 | Calls were cut off at the end of `STOP_SECONDS` | |

### How it is

At `HEALTH_PORT`, whatever the name in `Host`. It is a port of its own, so that no path of a contract is taken, and so that it stays inside the environment.

| Path | 200 | 503 |
| :--- | :--- | :--- |
| `/livez` | The process works, also while it migrates | It has to be started again, such as after it [lost its connections](store.md#when-the-contract-changes) to PostgreSQL |
| `/readyz` | It takes calls | It is starting or stopping |

The answer has no details. They stand in the log.

### What it writes

One line for each event, to the standard error. In the image, a line is a JSON object with `time`, `level` and `message`, and with `error` where there is one. Neither secrets nor the content of items are written. The standard output holds the line `listening` with the address and nothing else, for the program that started it.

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

A build keeps to this page when it passes the cases of `conformance/running/`, which start it as a process and as an image. The state is that of 26 December 2026.

| | Requirement | Java | Node.js |
| :--- | :--- | :--- | :--- |
| P1 | Reads `package.yaml`, against a schema in `schema/` | no | no |
| P2 | Starts a folder, and finds hooks and page by their place | no | no |
| P3 | Refuses a package for another version | no | no |
| R1 | Reads the port from the environment | no, an argument | no, an argument |
| R2 | Listens on every address when told to, and then needs `PUBLIC_ADDRESS` | no, this machine only | no, this machine only |
| R3 | Reads the database and the sign-in from the environment | yes | yes |
| R4 | Reads secrets from files | no | no |
| R5 | Listens only when the data is ready | yes | yes |
| R6 | Answers `/livez` and `/readyz` | no | no |
| R7 | Ends the calls under way when it stops | no | no, the database closes first |
| R8 | Uses the exit codes | no | in part: 1 for files, 2 for arguments |
| R9 | Writes one line for each event, as JSON when told to | no | no |
| R10 | Has an image, released with a version | no | no |

## To decide

| Question | Recommendation | Its price |
| :--- | :--- | :--- |
| May the image start with data in memory? | Only with `DATABASE_URL=memory`. A forgotten variable would otherwise lose data | One more line for a first try |
| Health on a port of its own? | Yes. A path beside those of the contract could be taken, and would be public | A second port to configure |
| Where do images and packages of this project appear? | Images on ghcr.io, and the packages of Node.js on npm with the same version | Every release has to be kept up |
| Which build comes first? | Node.js, then Java by the same cases | Java waits |

## Limits

- Messages between processes are not part of this page. The broker lives in the process, so an application that waits for messages of another one cannot get them yet.
- Backups, https, and the limits for memory and processor are matters of the environment.
- Hooks are code. An environment that runs applications of strangers has to separate them itself, since a container alone is not enough for that.
