# Java and OOP conventions — diwakae backend

Binding for every subagent writing code in this repository. Read it before you write or change code.
These rules are not suggestions and they are not limited to new lines: **enforce them repo-wide inside
the packages you own**, and bring a class you are already editing up to the standard. Do not refactor
packages you do not own — report the violation to the owning agent instead.

Java 21, Spring Boot 4.1.1, package-by-feature under `co.za.diwakae`. If a rule here conflicts with
`mvp2-specification.md` or with a framework requirement, stop and report the conflict. Do not silently
pick one.

## 1. SOLID, concretely

| Principle | In this codebase |
|---|---|
| Single responsibility | Controllers bind, validate and delegate — nothing else. Services own business rules. Repositories own queries. Entities own invariants. One class, one reason to change. |
| Open/closed | New behaviour goes into a new small collaborator or strategy, not into another `if`/`boolean` flag inside an existing method. |
| Liskov | No extending a concrete class for reuse. A subtype must honour the parent's contract — no `UnsupportedOperationException` stubs, no narrowing of preconditions. |
| Interface segregation | Interfaces at seams are narrow: the two or three methods callers actually use. No god interfaces. |
| Dependency inversion | Depend on interfaces at real boundaries (repositories, `MailService`, storage, image processing), never on concrete infrastructure from a service. |

**What SOLID does not mean here.** Do not create an interface for a class with one implementation and
no test double. Do not add factories, builders, managers, handlers or DI containers for their own sake.
Abstraction must earn its place through a second implementation, a mocked boundary, or a genuine
cross-package seam. Over-abstraction is a violation of this document, not compliance with it.

## 2. Packages and layering

- Keep the existing layout: `co.za.diwakae.<feature>` with `dto` and feature sub-packages. No new
  "service", "util" or "common" dumping grounds.
- A feature may call another feature's service. It must not reach into another feature's repository or
  entity. Cross-feature reads go through a published service method or a read-only query interface.
- No circular feature dependencies. If you need one, the design is wrong — raise it.
- Static utility classes are a last resort. A `Util`/`Helper`/`Utils` class needs a justification in
  your report; prefer a small injected collaborator.

## 3. Dependency injection

- Constructor injection only, fields `private final`.
- No field or setter `@Autowired`. No `new` for a collaborator inside a service — inject it.
- Never inject `ApplicationContext` to look beans up. That hides dependencies and defeats the type system.
- No static mutable state. No singletons outside the Spring container.
- Optional collaborators (for example a `JavaMailSender` that only exists in prod) are injected as
  `ObjectProvider<T>` or `Optional<T>` — not as a `@Nullable` field, and never by catching
  `NoSuchBeanDefinitionException`.

## 4. Immutability, `null`, `Optional`

- Return `Optional<T>` from lookups that can miss. Never use `Optional` for a field or a parameter.
- Never return `null` for a collection or array — return `List.of()` / an empty array.
- Prefer empty collections over `null` in DTOs. If a request field is absent, either have a default or
  reject it with a validation error; do not let `null` travel through three layers.
- Use `Objects.requireNonNull` at construction boundaries. Fail at the edge, not in the middle.
- Prefer immutable values. If a class is a value object, make it a record.
- No `null`-based sentinels. No `-1` as "not set".

## 5. DTOs, records and entities

- Requests and responses are records (`Record`), not mutable classes with getters and setters. Records
  give equality, `toString` and immutability for free and cannot drift from the documented contract.
- Never return a JPA entity from a controller. Map to a response record in the service.
- Entities are not records. They are JPA-managed classes with protected no-arg constructors, and they
  carry only invariants — not business workflows, not mail sending, not HTTP knowledge.
- Validation annotations live on request records (`jakarta.validation`), not on entities.
- No Lombok in new code, and do not add a dependency for it. Write the small amount of code.

## 6. Errors

- Throw a domain exception; `GlobalExceptionHandler` maps it to the standard `ErrorResponse`. Never
  hand-roll error JSON, never return a raw `Map` of error fields.
- One exception type per failure meaning — do not overload a single exception with a status flag.
- Do not catch `Exception`. Catch the specific type, and only when you can do something about it. If
  you log and rethrow, keep the cause attached (`throw new X(msg, cause)`).
- Public endpoints must not leak internals in a message: no SQL, no stack traces, no file paths.

## 7. Java language

- `java.time` only: `Instant`, `OffsetDateTime`, `LocalDate`. No `java.util.Date`, `Calendar` or
  `Timestamp` in new code. Event dates stay SAST (`+02:00`).
- `enum` for closed sets of values. Sealed interfaces when a closed set needs behaviour. Exhaustive
  `switch` expressions without a silent `default` — the compiler should flag a new case.
- Streams only when they are clearer than a loop, and never for side effects. Do not nest more than two
  stream operations deeply; a plain loop is allowed.
- `var` only when the type is obvious from the right-hand side.
- No raw types. No wildcard imports. No `System.out` — use the logger.
- Text blocks for multi-line SQL and mail bodies.
- Do not swallow `InterruptedException`; restore the flag.

## 8. Persistence

- Queries live in repositories. No JPQL or SQL strings in services or controllers.
- N+1 is a bug: fetch what you need with a join fetch or an explicit projection, not a lazy loop.
- Schema changes are Flyway migrations owned by `diwakae-deployment`. Prod runs `ddl-auto=validate`,
  so an entity that disagrees with a migration fails the boot. Never edit an applied migration.
- Pagination parameters are validated (`page >= 0`, `1 <= size <= 100`) and mapped to `Pageable`, not
  passed straight to the repository unchecked.

## 9. Tests

- One behaviour per test, named for the behaviour, arranged as arrange / act / assert.
- Mock only what you do not own (SMTP, filesystem, clock). Do not mock the class under test.
- Prefer real collaborators for pure logic. Integration tests exercise the HTTP contract through
  `MockMvc` and the persistence through the real datasource.
- A test must fail for the right reason: assert the status and the payload, not just "no exception".
- Every changed class needs a matching test change. `./gradlew test` must pass before you finish.

## 10. Rejected on sight

- Interface-per-class with a single implementation and no test double.
- `AbstractBaseManager`-style hierarchies and inheritance for code reuse.
- God classes, god services, and methods longer than roughly 25 lines doing more than one thing.
- Boolean-flag parameters that switch a method's behaviour (`save(x, true)`).
- `catch (Exception e) { log.error(...); }` — swallowing failures.
- DTOs that mirror entities field for field *and* leak entity structure to the API by accident.
- Refactoring code you do not own instead of reporting it.
- Editing `SecurityConfig`, migrations or the REST Docs sources without going through the owning agent.

## 11. Before you report

1. Does every class have one job, and does the package still make sense?
2. Are dependencies injected through constructors, and is every boundary an abstraction?
3. Did you avoid `null`, `Date`, raw types, wildcard imports and `System.out`?
4. Does every public endpoint return a record, not an entity?
5. Is `./gradlew test` green, and does each new behaviour have a test?
6. Did you cite the online documentation you relied on, and list any violation you found in a package
   you do not own?
