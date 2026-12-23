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

A **file** belongs to one running application. What it has answered is kept, also when the process is killed. A loss of power may take the last moments with it. **PostgreSQL** serves several instances of an application at once, and is the choice for a server.

When persons [sign in](sign-in.md) at a provider, the application does not start without `DATABASE_URL`. A forgotten setting would otherwise show only after the next restart.

## One application, one database

The first start makes the tables, one for each resource, and records them in the table `__hexagon_columns`. Every later start compares that record with the contract. If they differ, the application does not start and says where. So two applications do not share a database, but they can share a server: with `?currentSchema=` in the address each one gets a schema of its own. The user of the application needs the right to make tables in it.

An application [made of others](../README.md#applications-as-parts) keeps the data of each part apart. A part named `library` gets the file `data-library` beside `data`, or the schema `orders-library` beside `orders`. In PostgreSQL the user of the application then needs the right to make schemas.

Lists have the same order in both databases. Texts sort by the codes of their letters, so `Zebra` stands before `apfel`. Items without a value come first upwards and last downwards.

## Limits

- Backups are the matter of whoever runs the database.
- The sessions of a [sign-in](sign-in.md) and the messages of the broker in `Start` stay in one process. A second instance shares the data, and not those.
- The [Spring starter](spring.md) uses the `DataSource` of the application, H2 or PostgreSQL. It makes tables that are missing and compares nothing, because the application may care for its tables itself. The readable Spring code uses H2.
- [Large runs in chunks](rules.md) keep their progress in H2.
