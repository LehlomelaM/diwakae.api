# MVP1 — Config / Security (diwakae-security)

**Audience:** the `diwakae-security` subagent. **Read this before changing security wiring**
(`SecurityConfig`, `JwtAuthenticationFilter`, access rules, CORS, CSRF, method security).

This is the authoritative MVP1 requirement set for the security domain, derived from the
project spec. Every item cites its source; nothing here is a new requirement. The checklist below
is what must hold for MVP1 — verify it, don't just skim it. Suggestions that are *not* spec
requirements live separately in `suggestion.md` (project root).

Sources: `mvp1-specification.md`, `src/docs/API.md`, `src/docs/TECHNOLOGIES.md`.

## Toolchain / docs version

- [ ] Spring Boot **4.1.1** ships Spring Security **7.1.1**; read the version-matched reference at
      <https://docs.spring.io/spring-security/reference/>.

## Scope

- `config/` holds the Security and CORS configurations (`mvp1-specification.md:47`).
- `JwtAuthenticationFilter` (in `auth/`) is the servlet filter that populates the `SecurityContext`
      from a bearer token. Token issue/verify (`JwtService`) belongs to `diwakae-auth`.

## Roles

- [ ] Two roles exist: `VENUE` and `USER` (`src/docs/API.md`, `mvp1-specification.md:24`).

## Endpoint access rules

- [ ] `POST /api/auth/register` is reachable without a token (`mvp1-specification.md:65`).
- [ ] `POST /api/auth/login` is reachable without a token (`mvp1-specification.md:66`).
- [ ] `POST /api/events` is a protected route: only a logged-in `VENUE` can create an event
      (`mvp1-specification.md:67`).
- [ ] `GET /api/events` is a public route (`mvp1-specification.md:68`); the optional `cityId` and
      `genreId` feed filters do not change access (`src/docs/API.md`).
- [ ] `GET /api/events/filters` is a public route (`src/docs/API.md`).
- [ ] `GET /api/cities` is a public route (`mvp1-specification.md:75`).
- [ ] `GET /api/genres` is a public route (`src/docs/API.md`).

## Authentication mechanism

- [ ] JWT is sent as `Authorization: Bearer <token>` (`src/docs/API.md`).
- [ ] JWT tokens are handled with jjwt (`src/docs/TECHNOLOGIES.md`).

## Status codes

- [ ] Missing/invalid token returns `401` (`src/docs/API.md`).
- [ ] A non-`VENUE` attempting to create an event returns `403` (`src/docs/API.md`).

## CORS

- [ ] CORS is configured as part of the `config/` security configuration
      (`mvp1-specification.md:47`).

## CSRF & method security

- [ ] CSRF is disabled (stateless JWT API); sessions are `STATELESS`.
- [ ] Method security (`@EnableMethodSecurity` / `@PreAuthorize`) is used as defense-in-depth on
      top of the URL access rules.

## JWT authentication filter

- [ ] `JwtAuthenticationFilter` validates `Authorization: Bearer <token>` and populates the
      `SecurityContext` with `ROLE_<role>`; it delegates token parsing to `JwtService`.
- [ ] The filter is registered with a disabled `FilterRegistrationBean` so it does not run twice.

## AI note

- The `React` dev server proxies `/api` to the backend (`src/docs/API.md`).
