# Where the data goes

Without a word the data lives in memory: good for trying an application, and gone when it ends. The place where the application runs names a database that lasts. The files of the application do not change.

```sh
DATABASE_URL=jdbc:h2:file:./data Start weave.yaml                     # a file on this machine
DATABASE_URL=jdbc:postgresql://db.example/orders DATABASE_USER=orders DATABASE_PASSWORD=… Start weave.yaml
```

| Variable | Meaning |
| :--- | :--- |
| `DATABASE_URL` | `jdbc:h2:file:` and the path of a file, or `jdbc:postgresql:` and what the [driver](https://jdbc.postgresql.org/documentation/use/) expects. The word `memory` says that the data may be lost |
| `DATABASE_USER`, `DATABASE_PASSWORD` | Who the application is for the database, if it asks |

A **file** belongs to one running application, which holds the file with the ending `.lock` beside it. What it has answered is kept, also when the process is killed. A loss of power may take the last moments with it. **PostgreSQL** serves several instances of an application at once, and is the choice for a server.

When persons [sign in](sign-in.md) at a provider, the application does not start without `DATABASE_URL`. A forgotten setting would otherwise show only after the next restart.

## One application, one database

The first start makes the tables, one for each resource, and records what it has made in tables whose names begin with `__hexagon`. Every later start compares that record with the contract. So two applications do not share a database, but they can share a server: with `?currentSchema=` in the address each one gets a schema of its own. The user of the application needs the right to make and change tables in it.

An application [made of others](../README.md#applications-as-parts) keeps the data of each part apart. A part named `library` gets the file `data-library` beside `data`, or the schema `orders-library` beside `orders`. In PostgreSQL the user of the application then needs the right to make schemas. Each part has migrations of its own, in its own weave file. The name of a part belongs to its data: whoever changes the name renames the file or the schema too.

Lists have the same order in both databases. Texts sort by the codes of their letters, so `Zebra` stands before `apfel`. Items without a value come first upwards and last downwards.

## Lists and objects in an item

A property may be a list or an object, such as the lines of an order. It is kept in one column as JSON, so an item is written with its lines or not at all. Lists keep their order, and numbers their value to the last digit. An empty list is something else than none.

```yaml
Order:
  type: object
  required: [id, lines]
  properties:
    id: { type: string, readOnly: true }
    lines: { type: array, minItems: 1, items: { $ref: "#/components/schemas/Line" } }
```

The contract is checked inside too. A refusal names the property as always, and in `at` the place as a [JSON pointer](https://www.rfc-editor.org/rfc/rfc6901):

```json
{ "status": 400, "errors": [ { "property": "lines", "message": "must have a minimum value of 1", "at": "/lines/1/quantity" } ] }
```

- Nobody can search or sort by such a property.
- `readOnly` and `writeOnly` have no effect inside of it, so the application does not start with them there.
- An integer inside may have at most 64 bits, as everywhere. The schemas behind `allOf`, `anyOf`, `oneOf`, `prefixItems` and `patternProperties` are not asked for this.
- An entry may hold names that the contract does not know, unless its schema says `additionalProperties: false`. They are kept.
- Whoever writes to the table without the application has to write the JSON as the application does, in one line without spaces. Otherwise an action finds a list that it does not know, and answers 409.

## References between resources

A property may hold the id of an item of another resource, such as the customer of a delivery. The weave file names that resource by its path:

```yaml
resources:
  /deliveries:
    driven: sql
    references: { customer: /customers }
```

- **Writing:** The named item has to be there. Otherwise a new or changed item is refused with 422, and the answer names each such property in `errors`. The same holds for a value that an action sets. A property without a value names nothing.
- **Deleting:** An item stays as long as another one names it: the answer is 409. An item that names only itself can go.
- **At the same time:** Writes of resources that refer to each other wait for one another, so that no item is deleted while another one begins to name it. In PostgreSQL this holds across all instances of the application. Resources without references do not wait, unless [a rule asks for other items](rules.md#a-rule-that-asks-other-items).
- **Older items:** A reference may come to a contract whose items are already stored. An item that names nothing real stays, and can still be changed, as long as the reference itself does not change. So nothing is reported at the start.

The property is a text and not `id`, and both resources stand in the same file and use the driven adapter `sql`. Otherwise the application does not start. A reference cannot stand inside a list or an object, and cannot name an item of another [part](../README.md#applications-as-parts). The tables get no foreign keys, so whoever writes to them without the application is not checked. The readable Spring code refuses references; the slim application knows them.

## Totals of an item

What a customer still owes, or how many hours a project took, follows from other items. A total is such a sum or count, which the application works out at each read, so it can never be out of date.

```yaml
context: { unpaid: open }
resources:
  /customers:
    driven: sql
    totals:
      open: { sum: amount, of: /invoices, where: { customer: stored.id, status: context.unpaid } }
      invoices: { count: /invoices, where: { customer: stored.id } }
```

The properties `open` and `invoices` stand in the contract of the customer as `readOnly`, a sum as `number` or `integer` and a count as `integer`.

- **Conditions:** They are written as those of [a rule that asks other items](rules.md#a-rule-that-asks-other-items). Their values come from the item itself, `stored`, or from the `context`. A value that the item lacks fits nothing, so the total is 0. A total over its own resource does not count the item itself.
- **Reading:** Each answer that holds the item holds its totals: a list, a read, and the answer to a write or an action. A caller cannot write them.
- **Storing:** A total has no column. A total that changes does not change the item, so its `ETag` stays.
- **Lists:** A list cannot sort or search by a total. It asks one question per item and total, so give a long list a `limit`, and the columns of the conditions an index.
- **Rules:** A rule cannot read a total. It asks for the sum or the count itself, so that writes at the same time wait for one another.

All resources stand in the same file and use the driven adapter `sql`. Otherwise the application does not start. The readable Spring code refuses totals; the slim application knows them.

## Groups of items

What was sold in each month, or to each customer, is no item that somebody writes. A resource can show such groups of the items of another one. Nobody writes them, and each read works them out anew:

```yaml
context: { paid: paid }
resources:
  /bills: {}
  /sales:
    groups:
      of: /bills
      where: { status: context.paid }
      by: { month: { month: issued }, customer: customer }
      totals: { amount: { sum: amount }, bills: { count: true } }
```

The contract describes `/sales` like any resource, with a `GET` of the list and, if you like, of one item. An item is then `{"id": "2026-05|Zoe", "month": "2026-05", "customer": "Zoe", "amount": 20.2, "bills": 2}`.

| Word | Meaning |
| :--- | :--- |
| `of` | The resource whose items are put into groups |
| `where` | The items that count, all without a word. Conditions are written as those of [a rule that asks other items](rules.md#a-rule-that-asks-other-items), and their values come from the `context` alone |
| `by` | What the items of a group have in common: a property as it is, or the period of a date. `{ year: issued }` shows `2026`, `{ quarter: issued }` shows `2026-Q2` and `{ month: issued }` shows `2026-05`, each as a `string` |
| `totals` | What the items of a group add up to: `{ sum: amount }`, or `{ count: true }` for how many they are |

- **Lists:** Everything that a list can do works with groups too: it finds, sorts, counts and answers page by page, by a total as well. `?month=2026-05&sort=-amount&limit=10` answers the ten best customers of May.
- **No value:** Items that lack a property form a group of their own, which lacks it too. A group with no item does not exist, so a month without a bill is not in the list.
- **Id:** It is made of the values in the order of `by`, with `|` between them. In a value, `~` stands as `~0` and `|` as `~1`, and a missing value as `~` alone. A caller can read a group by it, but it changes when the value does.
- **Keys:** A group can have texts, whole numbers and truth values in common. A property that the contract of the group requires must be required in the other resource too.
- **Limits of a group:** It offers no write and no `ETag`, it has no columns, and no item, rule, total or group can name it. What the contract shows comes from `by` or `totals`, except the `id`.
- **Access:** The roles of the group count, not those of the items, and neither does an [`own`](#items-of-ones-own) of the items. A person who may read `/sales` sees the sums of bills that this person may not read.
- **Size:** Each read goes through all items that count. Give the columns of the conditions an index once there are very many.

Both resources stand in the same file and use the driven adapter `sql`. Otherwise the application does not start. The readable Spring code refuses `groups`; the slim application knows them.

## The history of an item

Who changed a bill, and when? A resource can hold the history of another one. Nobody writes it: the application adds an entry with each change, in the transaction of the change.

```yaml
resources:
  /bills:
    state: status
    actions: { send: { from: open, to: sent } }
  /bill-changes:
    history:
      of: /bills
      item: bill
      at: at
      what: what
      by: workerId
      name: worker
      changed: changed
      values: [status, amount]
```

The contract describes `/bill-changes` like any resource, with a `GET` of the list and, if you like, of one entry. `GET /bill-changes?bill=…&sort=-at` then answers the history of one bill, the latest change first:

```json
[{"id": "019f…", "bill": "42", "at": "2027-01-02T09:43:10.518Z", "what": "send", "workerId": "mia", "worker": "Mia", "changed": ["status"], "status": "sent", "amount": 20.2}]
```

| Word | Meaning |
| :--- | :--- |
| `of` | The resource whose changes are told. Required |
| `item` | The property with the id of the changed item. Required. It is no [reference](#references-between-resources), so the item can be deleted |
| `at` | The property with the time of the change, a `date-time` in UTC |
| `what` | The property with what has happened: `create`, `update`, `delete` or the name of the action |
| `by`, `name` | The properties with the id and the name of the person. Both are absent where nobody was signed in, and where the application acted by itself, as with an action that is [due](#actions-that-are-due-by-themselves) or a message |
| `changed` | The property with the names of all properties that hold something else, a list of texts. It is empty for a deletion |
| `values` | Properties of the item that the entry keeps under the same name, as they are after the change, or as they were last before a deletion |

- **What counts:** Each item that is made, changed, moved by an action or deleted gets one entry, and so does each item of [an action with several items](#an-action-with-several-items). A change that leaves everything as it was gets none, and neither does one that is refused.
- **What is not told:** [Totals](#totals-of-an-item) follow from other items, so their changes are not in the history. What happened before the resource had a history is not either.
- **Names only:** `changed` also names a property that [not everybody sees](#properties-that-not-everybody-sees), but never its value. For a value in `values`, give the property its own `seen` below the history.
- **Access:** The roles of the history count, not those of the items. An [`own`](#items-of-ones-own) of the items does not narrow their history.
- **Lasting:** Entries stay when their item goes, and nothing removes them. They name persons and hold values, so think of this before you keep personal data in them.
- **No writes:** The contract offers only reads of a history. A resource may have several histories, such as a full one for a lead and a short one for everybody.
- **Size:** The history grows with each change. Give the column of `item` an index once there are very many.

Both resources stand in the same file and use the driven adapter `sql`. Otherwise the application does not start. The readable Spring code refuses `history`; the slim application knows it. The [page](ui.md) of an item shows its history with `lists`. What the operator keeps about all resources is the [audit](running.md#who-changed-what).

## Files of an item

A photo of the damage, the receipt of an expense: a resource can hold files at the items of another one. They lie in the same database, so one backup holds everything.

```yaml
resources:
  /bills: {}
  /bill-files:
    files:
      of: /bills
      item: bill
      content: content
      type: type
      name: name
      size: size
      at: at
      maxBytes: 10485760
```

The contract describes `/bill-files` like any resource with `GET`, `POST` and `DELETE`. The `content` is a `string` with `format: byte` and `writeOnly`. The `enum` of the `type` names the types that the application takes, and the `GET` of one file names the same ones beside `application/json`:

```sh
curl -X POST …/bill-files -H 'Content-Type: application/json' \
  -d '{"bill": "42", "type": "image/jpeg", "name": "roof.jpg", "content": "/9j/4AAQ…"}'
curl …/bill-files?bill=42                                  # what is known of the files
curl …/bill-files/019f… -H 'Accept: image/jpeg' -o roof.jpg # the file itself
```

| Word | Meaning |
| :--- | :--- |
| `of` | The resource at whose items the files lie. Required |
| `item` | The property with the id of the item. Required, and it must be there |
| `content` | The property with the content as base64. Required. No answer repeats it |
| `type` | The property with the type of the file, an `enum`. Required |
| `name` | The property with the name of the file, which a download gets |
| `size`, `at` | The properties with the number of bytes and the time of the upload, both `readOnly` |
| `maxBytes` | How many bytes one file may hold, up to 104857600, which is 100 MiB. Without the word 10485760, which is 10 MiB |

- **Large requests:** Only a `POST` of a file may be as large as `maxBytes` needs. Everything else ends at [`MAX_REQUEST_BYTES`](running.md#what-the-environment-sets). A larger file gets 413.
- **Never changed:** A file is added, read and deleted. Another version of it is another file.
- **With the item:** When the item is deleted, its files go too, in the same transaction. They do not stand in the way of the deletion. No hook of the files runs then and nobody's role for the files is asked, but a [history](#the-history-of-an-item) of the files tells of each one.
- **Access:** The roles of the files count, not those of the item. Whoever may read `/bill-files` sees the files of all bills, unless the files have an [`own`](#items-of-ones-own) themselves, which then names the person who has uploaded them. Where the items have an `own` that hides some from others, the files need one too.
- **Safety:** Nobody looks for viruses, and nobody checks that a file is what its `type` says. A browser gets each file as a download that may run and load nothing.
- **Memory:** A file lies in memory as a whole while it is sent, several times over. Set `maxBytes` no higher than you need.
- **Agents and documents:** An [agent](agents.md) can add a file and read what is known of it, but not its content. A resource of files has no [documents](documents.md).

The contents stand in a table `__hexagon_files` of the application's own. A [migration](#when-the-contract-changes) that drops the table of the files deletes them too. The [page](ui.md#files-of-an-item) of an item shows its files with `lists`, and there a person adds photos.

Both resources stand in the same file and use the driven adapter `sql`. Otherwise the application does not start. The readable Spring code refuses `files`; the slim application knows them.

## Items of one's own

A role decides about an operation, and so about all items of a resource. Often that is too much: everybody writes hours, but only a lead sees those of the others. A resource says whose an item is:

```yaml
resources:
  /hours:
    own: { by: workerId, name: worker, all: LEAD }   # an item belongs to whoever made it
  /tasks:
    own: { by: assignee, all: LEAD }                 # an item belongs to whoever it is assigned to
```

| Word | Meaning |
| :--- | :--- |
| `by` | The property, a `string`, that holds the id of the person an item belongs to |
| `name` | A property that gets the name of this person, for people to read. Then both stand in the contract as `readOnly` |
| `all` | The role, or the list of roles, that sees and changes the items of everybody. `true` stands for whoever is signed in, so that the items only keep who made them. Without it nobody does |

The contract decides between the two kinds. Where `by` is `readOnly`, the application writes it: an item belongs to whoever made it. Otherwise the caller writes it: an item is assigned.

- **Items of others:** To a person without a role of `all` they do not exist. A list leaves them out and counts without them, and a read, a change, a deletion or an action answers 404, as for an item that nobody has.
- **Assigning:** Without a role of `all` a person can write only items of one's own. An item without a value gets the id of the person who writes it, and the id of somebody else is refused with 422. So `by` is best not `required` in the contract. With a role of `all`, an item that names nobody stays unassigned.
- **Keeping:** A `readOnly` owner stays when somebody else changes the item. An action can hand the item over, with `set: { workerId: to }`.
- **No owner:** An item that names nobody, such as one that is older than `own`, is seen only by the roles of `all`. Nobody else can take it.
- **The id:** It is the one that the [sign-in](sign-in.md) gives, at a provider of OpenID Connect the claim `sub`. An invented person has the name as the id. Under Spring Boot it is the name that the servlet request tells.
- **Without a person:** Messages and [actions that are due](#actions-that-are-due-by-themselves) reach all items, since nobody calls. An item that a message makes belongs to nobody, unless the message brings the value of a writable `by`.
- **What counts all items:** [Totals](#totals-of-an-item), [groups](#groups-of-items), [references](#references-between-resources) and [rules that ask other items](rules.md#a-rule-that-asks-other-items) go through the items of everybody. A group can have an `own` too, by a property of its `by`, so that everybody reads only the sum of one's own hours.

Every operation of the resource needs a sign-in in the contract, and the resource uses the use case `crud` and the driven adapter `sql`. Otherwise the application does not start. Readable Spring code does not check who may do what, so it takes no `own` either; the slim application does.

## Properties that not everybody sees

Workers write what they did on a job, and only the office and a lead see what it costs. A resource says who sees a property:

```yaml
resources:
  /jobs:
    seen: { price: LEAD, note: [LEAD, OFFICE], phone: true }
```

A role, a list of roles of which one is enough, or `true` for whoever is signed in. Everybody who may read the item sees the other properties.

- **Reading:** An answer to somebody else lacks the property, as if it had no value: in a list, in an item, after a change or an action, in a [document](documents.md) and for an [agent](agents.md). The [page](ui.md) leaves out its field.
- **Writing:** A `POST` or `PUT` that names it is refused with 403, also with `null`. A `PUT` without it keeps its value, so nobody deletes what nobody showed them.
- **Searching:** A list that is asked for it or sorted by it answers 403, since that would tell the value. `q` does not look into it.
- **Actions:** Who may do an action may also give what it takes, and `set` can store that in the property. The answer lacks it all the same.
- **What still reads it:** [Totals](#totals-of-an-item), [groups](#groups-of-items), [rules that ask other items](rules.md#a-rule-that-asks-other-items), messages and hooks get every value. A sum of a hidden property tells something of it, so the sum needs roles of its own: a total can stand in `seen` too, and a group is a resource with its own operations. The name of a file, and the text of a refusal that a rule or a hook writes, go to whoever asks.
- **The contract:** An item that lacks the property must fit it, so the property is not `required`. A rule that reads it from `stored`, `proposed` or `referenced` therefore says [what stands in for it](rules.md#a-value-that-may-be-missing). Say in the description who gets it. The contract itself is no secret, and neither is the name of the property.

The `id`, the state and a property that the contract requires cannot be hidden. The resource has a REST operation and uses the use case `crud` and the driven adapter `sql`. Otherwise the application does not start. In an application without a sign-in nobody has a role, so nobody sees such a property. Readable Spring code takes no `seen`; the slim application does.

## Consecutive numbers

A bill needs a number that follows the last one, with no gap and never twice, also when two persons send a bill at the same moment. The application gives it:

```yaml
resources:
  /bills:
    driven: sql
    numbers:
      entry: { start: 100 }
      number: { form: "R-{year}-{number:4}", date: issued, in: [sent, paid] }
    state: status
    actions:
      send: { from: draft, to: sent, set: { issued: issued } }
```

The first bill gets the `entry` 100 when it is made. Once it is sent, its `number` is `R-2026-0001`. Both properties stand in the contract as `readOnly`.

| Word | Meaning |
| :--- | :--- |
| `start` | The first number of the row, 1 without a word |
| `form` | What a text shows. `{number:4}` is the number with at least four digits, `{number}` the number alone. `{year}` is the year of the `date`, and each year then has a row of its own that begins at `start`. Without a `form` the property is an `integer` |
| `date` | The property with `format: date` whose year the form shows |
| `in` | The states of an item that has a number. Without it each item gets one when it is made |

- **Writing:** An item gets its number with the write that stores it. When that write fails, nobody has had the number, and the next item gets it. An item without the `date` that its number needs is refused with 422.
- **Keeping:** A number stays with its item, also when the date or the state changes later. What a caller, a hook or a message brings for it has no effect.
- **Deleting:** The number of a deleted item is not given again. Where a gap must not come to be, the contract offers no `DELETE`, or the store [keeps items that others name](#references-between-resources).
- **Later:** A contract can get `numbers` when items are there already. A row goes on after the highest number that the items show in its form and year. An item that lacks its number gets it at its next write.
- **Order:** The numbers follow the order of the writes, and not that of the dates.
- **Messages:** A message about the write holds the number. Before the write, the message is checked with a number that stands in for the later one.
- **Rules:** A rule before the write that gives the number does not see it yet.

Writes that give numbers of one resource wait for one another. The readable Spring code refuses `numbers`; the slim application knows them.

## Actions that are due by themselves

A reminder goes out 30 days after the bill, and an offer ends three days before its date, without anybody thinking of it. The action says when it is `due`, and the application does it:

```yaml
resources:
  /bills:
    driven: sql
    state: status
    actions:
      send: { from: draft, to: sent }
      remind: { from: sent, to: reminded, due: { days: 30, after: issued } }
      pay: { from: [sent, reminded], to: paid }
```

| Word | Meaning |
| :--- | :--- |
| `{ days: 30, after: issued }` | Due from the 30th day after the date in `issued` |
| `{ days: 3, before: until }` | Due from the third day before the date in `until` |
| `{ on: ends }` | Due from the date in `ends` itself |

- **When:** The application looks at its start, before it takes calls, and then each minute. What became due while it stood still is done at the next start.
- **Which items:** Those in a state of `from` whose date has come. An item without the date is never due. The date is a property with `format: date`, so the day counts and not the hour.
- **The day:** It begins in the time zone that the environment variable [`TIME_ZONE`](running.md#what-the-environment-sets) names, otherwise in that of UTC.
- **Like any call:** Rules, hooks, numbers and messages take part, so `remind` can send a message. Nobody's role is asked, since nobody calls. A person whose role allows it can still call the action earlier.
- **Once:** The action leads to another state, so it is not due again, and several instances do not do it twice. An application whose actions would lead an item back by themselves does not start.
- **Several steps:** A first and a second reminder are two actions. Where both are overdue, one round does one after the other.
- **Refused:** If a rule refuses, the item stays as it is, the operator is told once, and the next round tries again. Other items do not wait for it.

The action can have an input only if the contract does not require it. The resource uses the driven adapter `sql`; without a database the data in memory is looked at in the same way. The readable Spring code refuses `due`; the slim application knows it.

## An action with several items

All finished bills go out together, and if one of them cannot, none does. The contract offers that with the path of the action beside the items, and the weave file needs no word for it:

```yaml
paths:
  /bills/{id}/send:          # one bill
    post: { … }
  /bills/send:               # several bills in one call
    post:
      requestBody:
        required: true
        content:
          application/json:
            schema:
              type: object
              required: [ids, issued]
              properties:
                ids: { type: array, items: { type: string }, minItems: 1, maxItems: 100, uniqueItems: true }
                issued: { type: string, format: date }
      responses: { "200": { … } }     # the list of the changed items, in the order of ids
```

- **The body:** `ids` names the items, at most as many as `maxItems` says, and that is 1000 or less. Beside it stands what the action takes for one item, and every item gets the same.
- **All or none:** Each item goes through the action as if it came alone, with its state, rules, hooks, numbers and messages. The first refusal ends the call with its own status, such as 409, and `Item <id>:` before the reason. Then nothing has changed, and no number is used up.
- **Messages:** They go out once all items are stored, one for each item.
- **Who may do it:** The call has a `security` of its own, so it can ask for another role than the action with one item. [Items of others](#items-of-ones-own) do not exist here either.
- **Versions:** The call takes no `If-Match`. Each item is changed as the call finds it, if its state still allows that.
- **The page:** The list shows boxes to choose items, and below it the actions that all the chosen ones allow.
- **Hooks of your own:** What a hook does outside the database, such as sending a mail, is not undone when a later item refuses. Let it follow from a message.

Without an action of the same name on one item, such a path is a resource of its own, as before. `GET /bills/send` still reads the item with the id `send`. All writes of such a resource wait for one another, as [references](#references-between-resources) have it.

The resource uses the driving adapter `rest`, the use case `crud` and the driven adapter `sql`. Otherwise the application does not start. [Agents](agents.md) and [scenarios](scenarios.md) do the action one item at a time. The readable Spring code refuses it; the slim application knows it.

## When the contract changes

The tables follow the contract at the next start. Most changes need no word:

| The contract | The data |
| :--- | :--- |
| has a new resource, or a new property that is optional | A new table, or an empty column |
| has a new property that is required and has a `default` | Every item gets the default |
| says `number` instead of `integer` | The same values |
| no longer knows a property or a resource | Stays in the database, and the start says so |
| has another limit, such as `maxLength` | The start counts the items that break it, and serves them |

What the application cannot know, it asks. It does not start, names every open question at once, and has changed nothing. The answers stand in a file beside the weave file, which names it with `migrations: migrations.yaml`:

```yaml
"2026-02-03 requests are leaves":
  rename: { requests: leaves, leaves.days: duration }
"2026-03-12 nobody waits any more":
  values: { leaves.status: { waiting: open } }
"2026-04-01 every leave has a priority":
  fill: { leaves.priority: 5 }
```

| Verb | What it does | Needed when |
| :--- | :--- | :--- |
| `rename` | Gives a table or a column its new name | One name is gone while it holds data, and another one is new |
| `fill` | Sets a value where there is none, and makes the column if it is missing. For a list this is a list, such as `[]` | A new property is required and has no `default` |
| `values` | Replaces texts by others | An `enum` no longer knows a word that items have |
| `drop` | Deletes a table or a column with its data | A name comes back, and what it held before is of no use |
| `keep` | Says that a name that is gone is no rename, or that data from before may come back | As for `rename` and `drop` |

Data that comes back keeps its type: a kept column that the contract asks for with another type stops the start, as any other change of a type does, and loses nothing. A property with a new name can have the new type.

An entry names tables and columns as they are called at its place in the file, and its verbs run in the order of this table. A table takes its new name before its columns do. The [schema](../schema/migrations.schema.json) describes the form.

Entries stay in the file, and new ones stand at the end. Each database remembers what has run in it, so one that comes from an older version catches up with every entry it lacks. A new database starts with the tables of today and runs none. An entry that has run must not change. When the newer version has only added something and needed no entry, the older one does start, and what it does not know stays in the database.

### Back to an older version

An older version may start again on a database in which entries have run that its file does not have, as long as its file is the start of what has run. It changes no table then: the tables stay those of the newer version, and the older one only reads and writes what it knows. The database keeps the words of each entry that has run, so the older version can judge the entries it lacks without their file. It does not start when one of them

- renames a table or a column,
- drops a table or a column that it knows, or replaces its values,
- fills a column that it knows with a value that its contract does not take, or
- has words that are missing or cannot be read, as in a database from before this rule.

It does not start either when a table or a column that it knows is missing or has another type, when the newer version no longer serves a column that it knows, when the two versions keep revisions in different tables or name the column of the id differently, when the newer version says something else of what is inside a list or an object that the older one would rewrite as a whole, or when an item breaks its contract. The start then names every reason at once, and has changed nothing.

The first start of the older version marks the entries it lacks. A second instance of it starts beside the first. The next start of the newer version completes what the older one wrote: it fills where a value is missing, with the fills of the marked entries as the later entries change them, gives each required property its default, checks every item and renews every revision, so an `ETag` from before no longer matches.

A version between the two, whose file has some of the marked entries, completes those before it starts, and marks nothing new of them.

The completion fills every empty value of a filled column, also one that the newer version left empty on purpose, and also one whose contract allows no value. Of two fills of one column, the first one counts.

A second instance of the older version trusts the marks and reads no item again. A rebuild of the older version with the same migrations and a stricter contract must therefore not start beside one that marked.

The first start of a build with this rule on a database from before it records the words and shapes, and needs every other instance stopped, once.

A release that has needed no entry has nothing that an older version could judge. End each release with an entry, such as `"release 3": {keep: []}`, so that the way back stays open where it may.

`Start --check weave.yaml` finds mistakes in the file without a database: a name that does not exist at its place, a value of the wrong type or outside its `enum`, a required column that is dropped.

Afterwards every item is read once and compared with the contract. Items that lack a required property, or have a word that an `enum` does not know, stand in the way of the start. An `ETag` from before a migration that has changed its table no longer matches.

An empty table or column is not in the way when another one takes its name.

A migration happens completely or not at all, also when the process is killed in the middle of it. PostgreSQL does it in one transaction. For a file, the application changes a copy, which then takes the place of the file; so there must be room for both, and the address must name the file itself and not a link to it. While another instance runs, nothing is changed, and the start says so: stop all instances first, then start the new version. Starts at the same moment wait for each other for up to a minute. On PostgreSQL a change also waits a minute for whoever reads a table for a long time, such as a backup. Then the start gives up and says so.

If one part of an application has an open question, all parts stay as they are. Then one part changes after the other: when the process is killed between two of them, the next start of the same version does the rest.

An instance may lose its connections to PostgreSQL, and the data may change before it has new ones. It then answers no more calls about this data, and has to be started again. The instances find each other by locks of their sessions, so a pooler between them and the database must not share sessions, as PgBouncer does in its transaction mode.

The verbs treat a list or an object as one value, and none reaches inside. If the lines of an order get a new required property, the application does not start while old orders lack it. If they lose one and allow no others (`additionalProperties: false`), the start says how many items still have it.

There is no verb for a value that has to be computed from others, or for a change of the type. Add a property with a new name, let the application fill it, and give up the old one later.

## Messages beside the items

An application that lasts keeps its messages with its data, in three tables of each part:

| Table | What it holds |
| :--- | :--- |
| `__hexagon_outbox` | Messages that nobody has confirmed yet, with the number of tries and the time of the next one |
| `__hexagon_inbox` | Who has received which message, for 30 days |
| `__hexagon_set_aside` | Messages that a receiver could not handle, with the reason |

A message goes into the outbox in the transaction of the change that sends it, so there is never one without the other. [What an application may rely on](running.md#messages-between-applications) stands with the broker.

Nothing empties `__hexagon_set_aside`: a person has to look at it, and the log names each message that goes there. The receiver has noted such a message, so it does not come again by itself. Whoever wants another try, after the reason is gone, puts it back and lets the receiver forget it, in one transaction:

```sql
begin;
delete from "__hexagon_inbox" where receiver = '/loans create' and id = '4f0c…';
insert into "__hexagon_outbox" (id, channel, payload, attempts, due)
  select id, channel, payload, 0, now() from "__hexagon_set_aside" where receiver = '/loans create' and id = '4f0c…';
delete from "__hexagon_set_aside" where receiver = '/loans create' and id = '4f0c…';
commit;
```

Every other receiver of the channel gets the message again too, and those that have handled it skip it.

## Limits

- Backups are the matter of whoever runs the database.
- The sessions of a [sign-in](sign-in.md) stay in one process. A second instance shares the data, and not those.
- The [Spring starter](spring.md) uses the `DataSource` of the application, H2 or PostgreSQL. It makes tables that are missing and compares nothing, because the application may care for its tables itself. It refuses a weave file with `migrations`. The readable Spring code uses H2.
- [Large runs in chunks](rules.md) keep their progress in H2 or PostgreSQL.
