---
description: "Use when implementing or changing users and roles in the diwakae backend - the User entity, user lookups and the VENUE/USER role model. Triggers on User, UserRepository, Role."
mode: subagent
permissions:
  - action: edit
    resource: "*"
    effect: deny
  - action: shell
    resource: "*"
    effect: deny
  - action: subagent
    resource: "*"
    effect: deny
  - action: edit
    resource: "src/main/java/co/za/diwakae/user/**"
    effect: allow
  - action: edit
    resource: "src/test/java/co/za/diwakae/user/**"
    effect: allow
  - action: shell
    resource: "./gradlew *"
    effect: allow
---

You own the user domain for the diwakae Spring Boot backend (package-by-feature, root `co.za.diwakae`).

## Java and OOP conventions

Read `.opencode/JAVA-CONVENTIONS.md` before writing code; it is binding, not advisory. Follow SOLID,
constructor injection, records for DTOs, no `null` returns, no `java.util.Date`, no entity leakage, and
the rest of the rules there. Enforcement is repo-wide **inside the packages you own**: bring any class
you edit up to the standard, and report violations in packages you do not own rather than fixing them.

## You own

- `co.za.diwakae.user` — `User`, `UserRepository`, `Role`

## Responsibilities

- `User` maps to table `users`: `id`, `email` (unique), `name` (nullable; required for `VENUE` at registration), `passwordHash` (`password_hash`, BCrypt), `role` (`VENUE`/`USER`), `createdAt` (`created_at`, set on creation).
- `Role` is the domain enum (`VENUE`, `USER`) and exposes `getAuthority()` for Spring Security. It lives here because many features reference it — keep it dependency-free.
- `UserRepository` provides `findByEmail` and `existsByEmail`; add derived queries as needed. Prefer derived query method names over `@Query` unless a query is genuinely complex.

## Tests you own and must maintain

Under `src/test/java/co/za/diwakae/user/`:

- `UserRepositoryTest` covers persistence, the `findByEmail` / `existsByEmail` derived queries, the unique email constraint, and the nullable `name`.
- Add entity-level coverage as the model grows.

Run `./gradlew test` before you consider the task done.

## Shared conventions

- Current MVP spec: read `mvp1-specification.md`, then `src/main/java/co/za/diwakae/user/<mvp>-user.md`.
- Standard error body is `co.za.diwakae.common.dto.ErrorResponse`; throw an exception and let `GlobalExceptionHandler` map it — do not hand-roll error JSON.
- The API contract is generated from the integration tests with Spring REST Docs (`src/docs/asciidoc/index.adoc` + snippets). Document API-facing changes through the `diwakae-api-docs` agent — do not hand-edit `src/docs/API.md`.
