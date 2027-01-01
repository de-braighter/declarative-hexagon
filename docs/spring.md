# Spring Boot

The declarations say what an application does, not what it is built with. So the same `openapi.yaml`, `asyncapi.yaml` and `weave.yaml` can also become a Spring Boot application. There are two forms, and both do the same thing.

| | Readable code | Slim application |
| :--- | :--- | :--- |
| What is generated | A controller, a service and a repository for each resource, as Spring developers would write them | One class that starts the application |
| Where the behaviour is | In the generated code | In the skeleton, behind `hexagon-spring-boot-starter` |
| Depends on this project | No | Yes |
| After a change of the declarations | Generate again | Restart |
| Useful if | you want to read every step, or not depend on us | you want as little code as possible |

In both forms, generated code is never edited by hand. It is derived from the declarations and replaced each time. Your own code stays outside: it is a hook, or a part that replaces a generated one.

## Generate an application

Nothing is published yet, so install the modules first:

```bash
cd java
mvn install
mvn -q exec:java -pl spring-generator \
  -Dexec.args="readable ../example/library/weave.yaml com.example.library /tmp/library"
```

With `slim` instead of `readable` you get the other form. Either way the result is a complete Maven project:

| Where | Whose |
| :--- | :--- |
| `src/generated` | The generator's. Replaced each time. |
| `src/main` | Yours. |
| `pom.xml`, `application.yaml` | Written once with what the declarations need, then yours. |

What the declarations do not use does not appear. Without messages there is no broker, without a store there is no database.

## Readable code

This is one method of the library, as it is generated:

```java
public Loan approve(String id) {
  Loan loan = found(id, repository.find(id));
  if (loan.status() != LoanStatus.REQUESTED) {
    throw new ResponseStatusException(HttpStatus.CONFLICT, "'approve' is not allowed in state '" + loan.status().text() + "'");
  }
  loan = found(id, repository.update(loan.withStatus(LoanStatus.ACTIVE)));
  sender.loanApproved(loan);
  return loan;
}
```

Every handwritten hook in the weave file becomes an interface with the name it has there. The application provides it as a bean.
If it is missing, Spring names it at start. A hook bound to a [YAML rule](rules.md) instead generates a Java check in the resource package.

```java
@Component
class LoanRules implements AtMostFourWeeks {
  @Override
  public Loan apply(Loan loan) {
    if (loan.days() > 28) {
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A loan runs for at most 28 days");
    }
    return loan;
  }
}
```

A driven adapter of your own, such as `driven: fixedCurrencies`, turns the repository into an interface for you to implement. Messages go through the generated interface `MessageBroker`. Until you provide a bean for it, for example one for Kafka, they stay inside the process.

## Slim application

The starter weaves the file named by `hexagon.weave`. An aspect is set up when its [module](../README.md#take-only-what-you-need) is on the classpath, and is needed only if the weave file uses it. An application that lives on messages needs neither a web server nor a database. An action that is [due by itself](store.md#actions-that-are-due-by-themselves) takes the day of UTC, or of the time zone that `hexagon.time-zone` names.

Your own code is a bean of type `Aspect`:

```java
@Component
class LoanRules implements Aspect {
  @Override
  public void register(Registry registry) {
    registry.hook("atMostFourWeeks", ObjectNode.class, ObjectNode.class, LoanRules::atMostFourWeeks);
  }
  ...
}
```

It adds hooks and parts, and it replaces a default when it uses the same name, such as `sql`. A bean of type `Broker` connects the messages to a real broker. A bean of type `WovenResources` is there to call the use cases from your own code. Such a call passes no check of roles. The property `hexagon.max-request-bytes` says how large a request may be, 1 MiB where nothing is set.

### Who may do what

If the contract [asks for roles](../README.md#who-may-do-what), the security of your application says who somebody is. The starter asks the servlet request for the name and the roles, so Spring Security works without an adapter. The property `hexagon.person-from-servlet: true` confirms that there is something behind it; without it, the application does not start.

```java
@Bean
SecurityFilterChain security(HttpSecurity http) throws Exception {
  return http
      .oauth2Login(withDefaults())
      .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())   // the contract decides
      .csrf(csrf -> csrf.ignoringRequestMatchers("/expenses/**", "/policies/**"))
      .build();
}
```

- The role `LEAD` of the contract is the authority `ROLE_LEAD` in Spring Security.
- The starter itself refuses changes that come from another origin, or with a cookie and no origin. Spring's CSRF filter would ask for a token that the page does not send.

## The same tests

The [test skeleton](../java/examples/src/test/java/cloud/debraighter/hexagon/examples/ContractSuite.java) derives its tests from the contracts.
The build generates five [Spring examples](../java/spring-examples) in each form and runs the same suites against both.
The [shop suite](../java/examples/src/test/java/cloud/debraighter/hexagon/examples/ShopSuite.java) also checks the duration rule on both writes and validates the error bodies against OpenAPI.

The slim shop reuses the [standalone shop](../java/examples/src/main/java/cloud/debraighter/hexagon/shop/Shop.java) through the examples module.
Both interpret the same duration rule and check its bindings at startup. The readable shop generates its check from that rule at generation time.
The example build runs the [same check](../java/examples/src/main/java/cloud/debraighter/hexagon/shop/ShopBindings.java) before generation, even when tests are skipped.
The shared tests check the generated behaviour during the build.
[Spring-specific tests](../java/spring-examples/src/test/java/cloud/debraighter/hexagon/examples/SpringDifferencesTest.java) also cover startup, generation and custom queries.

## Limits

- The generator reports what it cannot express, such as an unknown `format`, instead of leaving it out silently.
- A name that the generated code needs itself, such as a schema called `Service`, gets a suffix: `ServiceItem`.
- Readable code can replace the driven adapter of a resource, but not the driving adapter or the use cases. The slim application can replace all three.
- Readable code reads requests as Spring does, the skeleton and the slim application follow JSON Schema. So readable code takes `null` for an optional property as not given and rejects it for a required one, even if the type allows null. It does not accept `14.0` as an integer. For query parameters, an empty value counts as not given, and `1` counts as `true`. It also rejects unknown query parameters where the skeleton ignores them, on a single item, and answers `HEAD` and `OPTIONS`.
- The skeleton and the slim application refuse a change that a page of another origin sends. Readable code does not: there it is up to Spring Security, which the application adds together with the sign-in.
- [Agents](agents.md) cannot use either form yet. The slim application says so at the start if somebody adds the aspect.
- The slim application reads its declarations from files, not from inside a jar.
- The tables are made for H2, and there are no transactions across several statements.
