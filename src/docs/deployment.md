# Diwakae API — Deployment Plan

Scope: the Spring Boot backend in this repository (`diwakae`) and the public edge that serves it.
The React frontend (`diwakae.ui`) is deployed to the same origin: nginx serves its build at
`https://diwakae.com` and proxies `/api` to the backend on loopback, so the API has no public
hostname of its own and no CORS is involved.

Event images are part of this plan: the API writes 480/960/1600 px JPEG variants under
`/opt/diwakae/media`, PostgreSQL stores only their metadata (`event_images`, migration V4), and
nginx serves `/media/` from the same directory.

MVP2 adds three runtime facts to this plan: a venue-profile schema (V5), email-verification schema
(V6), the event-date index (V7) and the contact-message table (V8); a site inbox (`MAIL_INBOX`,
default `dev@lehlo.co.za`); and outbound transactional mail through the Apple iCloud relay for
`lehlo.co.za` on port 587 (STARTTLS, app-specific password).

The multi-venue stage adds V9: the one-profile-per-account unique constraint is dropped and
`events.venue_profile_id` is added (nullable, indexed). V10 completes the switch: `venue_profile_id`
becomes NOT NULL and the old `events.venue_id` account link (column and its
`events_venue_id_fkey`) is dropped.

Recommended defaults recorded in section 9 (unmanaged Linux VPS on cloud.co.za, systemd deploy,
Flyway + seed + actuator pre-flight, `diwakae.com` same-origin edge). Adjust before executing.

---

## 1. Verdict: is a VPS viable?

Yes. For this app an unmanaged Linux VPS is not just viable, it is the best fit right now. The
workload is one small, stateless Spring Boot JAR (embedded Tomcat, port 8080) plus a PostgreSQL
database — exactly what a R130–R260/m KVM VPS handles.

cloud.co.za is a good account to already have:

- South African data centres (low latency for SA users, POPIA data residency).
- KVM, full root access, free static IP, DNS manager, VNC console.
- Ubuntu 24.04/22.04, Debian 12/11, AlmaLinux 9/8 templates.
- 99.9% uptime guarantee; snapshots and Acronis backups as paid add-ons.
- Instant resize up/down without contract lock-in.

Caveats you accept: you own OS patching, database backups, TLS renewal, monitoring, and incident
response, and one VPS is a single point of failure (the 99.9% SLA still permits ~43 min/month).

Sizing: LN0 (1 vCPU / 2 GB / 40 GB, R130/m) is the minimum; LN1 (2 vCPU / 4 GB / 80 GB, R260/m) is
recommended for comfort. App and database share the box.

## 2. App facts and pre-deploy blockers

| Fact | Source | Deployment impact |
|---|---|---|
| Spring Boot 4.1.1, Java 21 toolchain, Gradle wrapper 9.7.1 | `build.gradle` | Runtime needs a JRE 21; build with `./gradlew bootJar` |
| Port 8080; no default profile (`ActiveProfileGuard`) | `application.properties:3`, `config/ActiveProfileGuard.java` | The app refuses to start unless `SPRING_PROFILES_ACTIVE` is set (`dev` or `prod`); a forgotten `prod` used to boot on in-memory H2 and lose all data on restart |
| Prod requires `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` | `application-prod.properties:3-5` | No defaults; boot fails if unset |
| Production runs PostgreSQL 18.6 | live server (`SELECT version()`; Phase 3 install) | JDBC driver and Flyway are Boot-managed, so no app-side version pin |
| `ddl-auto=validate`; schema from Flyway | `application-prod.properties:6`, `db/migration/` | Baseline V1, seed V2, email normalization V3, event-image V4, venue-profile V5, email-verification V6, event-date index V7, contact messages V8, multi-venue V9 and required venue profile V10 create/evolve the schema; Hibernate `validate` proves code/schema agreement on every boot |
| `import.sql` is dev-only demo data with date-relative event dates | `import.sql:1-23`, `db/migration/V2__seed_reference_data.sql` | Prod reference data (4 cities, 7 genres) is seeded by Flyway V2; the demo venue/events remain dev-only — no Flyway migration inserts an event, so a fresh prod feed stays empty until a venue creates one. Demo dates are computed as `DATEADD('DAY', n, CURRENT_DATE)` plus a SAST `+02:00` time suffix, so the feed never goes stale (4 past events, 26 upcoming, New Year's Eve Gala pinned to 31 December). The seed inserts each event with `venue_profile_id` only (the `Event` entity maps that column, and dev schema comes from Hibernate), so no temporary column is added and `venue_id` is never written |
| Event images stored on local disk, max 3 per event, JPEG variants at 480/960/1600 px | `db/migration/V4__event_images.sql`, `application.properties:15-24`, `application-prod.properties:14-16` | DB stores metadata only (`object_key`, `position`, dimensions); files live under `app.media.root` — `./build/media` in dev (git-ignored), `/opt/diwakae/media` in prod — and nginx serves `/media/` from that directory |
| Upload limits: 10 MB per file, 12 MB per request | `application.properties:15-18` | nginx keeps the 1 MB server-wide cap and raises only the image-upload location to 13m for multipart overhead |
| Outbound mail via Apple iCloud relay (`smtp.mail.me.com:587`, STARTTLS, app-specific password) | `application-prod.properties` (`spring.mail.*`), `build.gradle` (`spring-boot-starter-mail`) | Only 587 is open outbound on this VPS; 465 and 25 are blocked, so STARTTLS submission is the single supported path. `SPRING_MAIL_USERNAME`/`SPRING_MAIL_PASSWORD` have no defaults and are required (fail-fast at boot). `mail.smtp.auth=true`, `starttls.enable=true`, and finite timeouts (5 s connect, 3 s read, 5 s write) are set because JavaMail's defaults are infinite and would pin a request thread on a dead relay |
| Verification / web-link / inbox config: `MAIL_FROM` (default `no-reply@lehlo.co.za`), `MAIL_INBOX` (default `dev@lehlo.co.za`), `APP_WEB_BASE_URL` (prod default `https://diwakae.com`) | `application.properties`, `application-prod.properties` | The verification link is `{app.web.base-url}/verify-email?token=...`; `MAIL_INBOX` is the address that receives contact-form notifications (and is offered as the reply address); all three values are non-secret and injected per environment |
| Contact form (public): body cap 16 384 bytes, 5 requests per IP per hour in-process, plus nginx `limit_req` | `application.properties` (`app.contact.*`), `diwakae-contact` | `POST /api/contact` is public, so it is capped twice: a pre-deserialization body-size interceptor and a per-IP fixed-window limiter. The limiter keys on the client IP, which is only the real caller while `server.forward-headers-strategy=framework` is active (see Phase 6) |
| Contact messages stored, never mailed as a channel | `db/migration/V8__contact_messages.sql` | MVP2 has no admin UI: read rows from `contact_messages` (indexes on `created_at`, `status`, `user_id`); `status` starts `NEW`, enforced by a check constraint along with the `category` values |
| Email verification: `users.verified_at` starts NULL and is **not** backfilled | `db/migration/V6__email_verification.sql` | Deliberate owner decision: accounts created before V6 must re-verify via `POST /api/auth/resend` then `POST /api/auth/verify`. Do not add an `UPDATE` to "fix" it |
| Venue profiles and images: an account may own several venue profiles, up to 3 images each | `db/migration/V5__venue_profiles.sql`, `V9__venue_profile_multi.sql`, `V10__events_require_venue_profile.sql` | V5 backfills a profile per existing `VENUE` user using `name` (email local-part when null); address fields and `venue_type` are placeholders (`''`, `'OTHER'`) until the venue edits them. V9 drops `venue_profiles_user_id_key` (the old one-profile-per-account rule) and adds the nullable, indexed `events.venue_profile_id`. V10 makes that column NOT NULL and drops `events.venue_id` with its `events_venue_id_fkey`; events now belong to a venue page only. `venue_profiles`/`venue_images` are owned by `diwakae-venue` |
| JWT secret is a committed placeholder; the login pass lives 2 h | `application.properties:57-58` | Must be overridden via `APP_JWT_SECRET`; rotating it logs everyone out. Until a pass can be revoked, its 2-hour lifetime is the only bound on a stolen token |
| CORS defaults to `http://localhost:5173`; production uses an exact allow-list | `application.properties:19-24`, `config/CorsConfig.java:29-63` | `app.cors.allowed-origins` is overridden with `CORS_ALLOWED_ORIGINS`; `app.cors.allowed-origin-patterns` is empty outside the `dev` profile, so no wildcard is used and credentials stay disabled |
| Actuator health endpoint | `build.gradle`, `application.properties:5-6`, `SecurityConfig.java:166-172` | `GET /actuator/health` is the only public non-`/api` **API** route: nginx proxies that exact path and 404s the rest of `/actuator`; it returns only `{"status":"UP"}` (`show-details` defaults to `never`). The mail health indicator is disabled (`management.health.mail.enabled=false`, `application-prod.properties:40-44`) because it opens a real SMTP connection on every probe: a relay outage must not turn this liveness route DOWN. `/media/**` is the other public path, but it is not an API endpoint: it is static event media served directly by nginx (and by the app in dev) |
| CI: GitHub Actions build + docs; no Dockerfile | `.github/workflows/ci.yml` | Pushes/PRs to `master` run `./gradlew clean check asciidoctor`, including `verifyBootJar` and the Testcontainers prod-parity test; the artifact is still shipped manually (Phase 8) |
| Stateless JWT auth, CSRF disabled | `config/SecurityConfig.java:49-58` | Horizontal scaling is easy later; `anyRequest().authenticated()` means any new public endpoint (e.g. `/actuator/health` or `GET /media/**`) must be explicitly permitted |

**The schema and seed blockers are closed by the Phase 0 changes already applied in this
repository; external configuration (datasource, JWT secret, iCloud relay credentials) is still
required before the first production boot, and the nginx edge (Phase 6) must be in place.**

## 3. Deployment options evaluated

| Option | Verdict | Why / why not |
|---|---|---|
| **A. VPS + systemd + native PostgreSQL + nginx + Certbot** (cloud.co.za) | **Recommended now** | Cheapest (R130–R260/m), SA-local latency, simplest correct thing for one JAR + one DB, uses the existing account. Cons: you patch and back up; one VM is one failure domain |
| **B. VPS + Docker Compose** (api + postgres + proxy) | **Viable alternative** | Reproducible immutable images, portable to any host later. Cons: Docker daemon, volumes, backups and networking add moving parts for no functional gain at this scale |
| **C. Fly.io `jnb` (Johannesburg)** | Not first choice | App can run in Johannesburg, but `jnb` has no managed Postgres and is not a gateway region — the database would live in Europe (latency on every query) or be self-hosted on a volume. JVM cold starts on scale-to-zero |
| **D. Render / Railway / Heroku / DigitalOcean App Platform** | Not recommended for prod | No African region: 150–250 ms added RTT for SA users, database equally far, costs usually exceed R260/m. Fine for demos |
| **E. Hyperscaler SA regions** — AWS Cape Town `af-south-1`, Azure South Africa North/West, GCP `africa-south1`; managed Postgres + App Runner/ECS, Container Apps, Cloud Run | Overkill now; growth path | Real managed database, scaling, compliance in-country. Cost typically multi-hundred R/month plus IAM/network learning curve. GCP Cloud Run + Cloud SQL is the cleanest serverless-Java route; keep min-instances >= 1 to hide JVM cold starts |
| **F. Kubernetes (EKS/AKS/GKE/k3s)** | **Do not use now** | Control plane cost and ops burden are disproportionate for one service and one database. Revisit with multiple services or a team |
| **G. AWS Lambda (Java)** | **Do not use** | Cold starts, Spring-on-Lambda adapters, connection management complexity; no benefit here |
| **H. cPanel Managed Linux VPS (cloud.co.za, R1,485/m)** | **Do not buy for this** | cPanel is PHP/web-oriented; it does not manage a Spring Boot JAR as a service. The unmanaged Linux VPS is the right product |
| **I. Shared hosting** | **Impossible** | No JVM service manager, no daemon/port control |
| **J. Windows VPS** | **No** | Java runs, but R280+ vs R130 for zero benefit |
| **K. Self-hosted PaaS on the VPS (Coolify/Dokploy)** | Optional later | Git-push deploys, TLS and a DB UI on one box; one more layer to learn now |
| **L. Free tiers** (Oracle Always Free, Fly small, Render free) | Dev/staging only | Sleeps, evictions, no SLA, capacity/approval caveats |
| **Packaging modernizations**: Spring Boot buildpacks (`./gradlew bootBuildImage`), Jib (no Docker daemon), GraalVM native (fast start, low RAM, more build complexity) | Later | Start with the plain JAR; adopt when containerizing |

## 4. Step-by-step: recommended path (Ubuntu 24.04 on cloud.co.za, systemd)

### Phase 0 — Repository changes (mandatory pre-flight, applied in this repository)

1. **Add Flyway** to `build.gradle`:
   ```groovy
   implementation 'org.springframework.boot:spring-boot-starter-flyway'
   runtimeOnly 'org.flywaydb:flyway-database-postgresql'
   ```
   Versions are managed by Spring Boot. Boot 4 moved Flyway auto-configuration into the
   `spring-boot-flyway` module, which this starter pulls in; a raw `org.flywaydb:flyway-core`
   dependency leaves `FlywayAutoConfiguration` off the classpath and prod fails on an empty schema
   with "missing table [cities]". In `application-dev.properties` add
   `spring.flyway.enabled=false` so the dev H2/`import.sql` flow is unchanged; prod runs migrations
   automatically before JPA starts.

2. **`src/main/resources/db/migration/V1__baseline.sql`** — must match the entities exactly
   (`User`, `Event`, `EventGenre`, `City`, `Genre`; `EventImage` is added by V4):

   ```sql
   CREATE TABLE users (
     id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
     email VARCHAR(255) NOT NULL UNIQUE,
     name VARCHAR(255),
     password_hash VARCHAR(255) NOT NULL,
     role VARCHAR(255) NOT NULL,
     created_at TIMESTAMPTZ NOT NULL
   );

   CREATE TABLE cities (
     id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
     name VARCHAR(255) NOT NULL UNIQUE
   );

   CREATE TABLE genres (
     id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
     name VARCHAR(255) NOT NULL UNIQUE
   );

   CREATE TABLE events (
     id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
     venue_id BIGINT NOT NULL REFERENCES users(id),
     title VARCHAR(255) NOT NULL,
     description TEXT,
     event_date TIMESTAMPTZ NOT NULL,
     city_id BIGINT NOT NULL REFERENCES cities(id)
   );
   CREATE INDEX idx_events_city_id ON events (city_id);

   CREATE TABLE event_genres (
     id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
     event_id BIGINT NOT NULL REFERENCES events(id),
     genre_id BIGINT NOT NULL REFERENCES genres(id),
     position INTEGER NOT NULL,
     CONSTRAINT uk_event_genres_event_position UNIQUE (event_id, position),
     CONSTRAINT uk_event_genres_event_genre UNIQUE (event_id, genre_id)
   );
   CREATE INDEX idx_event_genres_genre_id ON event_genres (genre_id);
   ```

   `ddl-auto=validate` then proves on every boot that code and schema agree. Alternative: generate
   the DDL with Hibernate schema export against a scratch PostgreSQL instead of hand-writing it.

3. **`src/main/resources/db/migration/V2__seed_reference_data.sql`** — production reference data
   only (no demo venue or demo events):

   ```sql
   INSERT INTO cities (name) VALUES ('Cape Town'), ('Durban'), ('Johannesburg'), ('Pretoria');
   INSERT INTO genres (name) VALUES ('Amapiano'), ('Afro beats'), ('Kwaito'), ('House'), ('hip-hop'), ('jazz'), ('Other');
   ```

4. **`src/main/resources/db/migration/V4__event_images.sql`** — event-image metadata for
   `diwakae-event` (up to 3 images per event, unique position, cascade on event delete):

   ```sql
   CREATE TABLE event_images (
     id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
     event_id BIGINT NOT NULL REFERENCES events(id) ON DELETE CASCADE,
     object_key VARCHAR(255) NOT NULL,
     position SMALLINT NOT NULL,
     width INTEGER NOT NULL,
     height INTEGER NOT NULL,
     created_at TIMESTAMPTZ NOT NULL,
     CONSTRAINT uk_event_images_event_position UNIQUE (event_id, position),
     CONSTRAINT ck_event_images_position CHECK (position BETWEEN 1 AND 3)
   );
   CREATE INDEX idx_event_images_event_id ON event_images (event_id);
   ```

   The table stores metadata only: `object_key` points at the JPEG variants on disk (480/960/1600
   px). Deleting an event cascades the rows, but `diwakae-event` must also remove the files.
   EXIF orientation is read with `com.drewnoakes:metadata-extractor:2.21.0` (Maven Central current
   stable), the only image dependency added for this feature. `SecurityConfig` already permits
   `GET /media/**` and role-gates the image upload/delete routes.

5. **MVP2 migrations** — `db/migration/V5__venue_profiles.sql`,
   `V6__email_verification.sql`, `V7__events_event_date_index.sql`,
   `V8__contact_messages.sql`, `V9__venue_profile_multi.sql` and
   `V10__events_require_venue_profile.sql`:

   ```sql
   -- V5
   CREATE TABLE venue_profiles (
     id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
     user_id BIGINT NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
     venue_name VARCHAR(255) NOT NULL,
     contact_person VARCHAR(255) NOT NULL,
     phone VARCHAR(64) NOT NULL,
     street_address VARCHAR(255) NOT NULL,
     suburb VARCHAR(255) NOT NULL,
     postal_code VARCHAR(16) NOT NULL,
     venue_type VARCHAR(64) NOT NULL,
     description TEXT,
     created_at TIMESTAMPTZ NOT NULL,
     updated_at TIMESTAMPTZ NOT NULL
   );
   -- backfill: one row per existing role = 'VENUE' user, venue_name/contact_person from users.name
   -- (email local-part when null); address fields and venue_type get placeholders ('', 'OTHER').

   CREATE TABLE venue_images (
     id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
     venue_id BIGINT NOT NULL REFERENCES venue_profiles(id) ON DELETE CASCADE,
     object_key VARCHAR(255) NOT NULL,
     position SMALLINT NOT NULL,
     width INTEGER NOT NULL,
     height INTEGER NOT NULL,
     created_at TIMESTAMPTZ NOT NULL,
     CONSTRAINT uk_venue_images_venue_position UNIQUE (venue_id, position),
     CONSTRAINT ck_venue_images_position CHECK (position BETWEEN 1 AND 3)
   );
   CREATE INDEX idx_venue_images_venue_id ON venue_images (venue_id);

   -- V6
   ALTER TABLE users ADD COLUMN verified_at TIMESTAMPTZ NULL;   -- deliberately NOT backfilled
   CREATE TABLE email_verification_tokens (
     id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
     user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
     token_hash VARCHAR(255) NOT NULL UNIQUE,
     expires_at TIMESTAMPTZ NOT NULL,
     used_at TIMESTAMPTZ,
     created_at TIMESTAMPTZ NOT NULL
   );
   CREATE INDEX idx_email_verification_tokens_user_id ON email_verification_tokens (user_id);

   -- V7
   CREATE INDEX idx_events_event_date ON events (event_date);

   -- V8
   CREATE TABLE contact_messages (
     id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
     category VARCHAR(32) NOT NULL,
     name VARCHAR(255) NOT NULL,
     email VARCHAR(255) NOT NULL,
     message TEXT NOT NULL,
     user_id BIGINT NULL REFERENCES users(id) ON DELETE SET NULL,
     created_at TIMESTAMPTZ NOT NULL,
     status VARCHAR(16) NOT NULL DEFAULT 'NEW',
     CONSTRAINT ck_contact_messages_category CHECK (category IN (
       'COMPLAINT', 'IMPROVEMENT', 'QUERY', 'SITE_PROBLEM', 'CONTENT_REPORT',
       'ACCOUNT_HELP', 'VENUE_PARTNERSHIP')),
     CONSTRAINT ck_contact_messages_status CHECK (status IN ('NEW', 'READ', 'CLOSED'))
   );
   CREATE INDEX idx_contact_messages_created_at ON contact_messages (created_at);
   CREATE INDEX idx_contact_messages_status ON contact_messages (status);
   CREATE INDEX idx_contact_messages_user_id ON contact_messages (user_id);

   -- V9: one account may own several venues; events move to the venue page.
   ALTER TABLE venue_profiles DROP CONSTRAINT venue_profiles_user_id_key;  -- UNIQUE only; FK stays
   ALTER TABLE events ADD COLUMN venue_profile_id BIGINT NULL REFERENCES venue_profiles(id);
   CREATE INDEX idx_events_venue_profile_id ON events (venue_profile_id);
   -- deliberately no backfill: nothing is deployed and there is no production data to keep

   -- V10: events now belong to a venue page only.
   ALTER TABLE events ALTER COLUMN venue_profile_id SET NOT NULL;
   ALTER TABLE events DROP CONSTRAINT events_venue_id_fkey;   -- V1's inline FK on venue_id
   ALTER TABLE events DROP COLUMN venue_id;                   -- no index ever existed on this column
   ```

   `verified_at` is deliberately left NULL for existing accounts: the owner decided that every
   pre-MVP2 account re-verifies through `POST /api/auth/resend` then `POST /api/auth/verify`.
   `users.verified_at` must agree with the `verifiedAt` field `diwakae-user` adds to the `User`
   entity, because prod runs `ddl-auto=validate`. `venue_profiles.venue_type` uses `'OTHER'` as the
   backfill value, so the `VenueType` enum in `diwakae-venue` must include `OTHER`.
   `contact_messages.category`/`status` check constraints list the `ContactCategory`/`ContactStatus`
   constants verbatim: adding an enum constant without a follow-up `V<n>` migration makes the
   insert fail at runtime, not at boot.

   V9 and V10 are deliberately split in two. V9 only removes the one-profile-per-account rule and
   adds the nullable `events.venue_profile_id`; it was applied while the running event code still
   wrote `events.venue_id`. V10 completes the switch now that the code maps `venue_profile_id`
   only: it makes the column NOT NULL and drops `events.venue_id` with its `events_venue_id_fkey`
   foreign key. No backfill is needed because nothing was deployed and there is no production data.

6. **Mail** — `org.springframework.boot:spring-boot-starter-mail` (no version, Boot BOM manages it)
   plus the `spring.mail.*` block in `application-prod.properties` described in section 2: iCloud
   relay `smtp.mail.me.com:587`, STARTTLS, app-specific password from the environment, finite
   timeouts. `application-dev.properties` deliberately sets no `spring.mail.host`, so dev has no
   `JavaMailSender` bean and the verification mail is a logged no-op.

7. **Health endpoint**: add `spring-boot-starter-actuator`; add
   `management.endpoints.web.exposure.include=health` to `application.properties`; permit it in
   `SecurityConfig` (otherwise `anyRequest().authenticated()` answers 401):
   `.requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()`.

8. **Proxy/hardening in `application-prod.properties`**:
   ```properties
   server.forward-headers-strategy=framework
   server.address=127.0.0.1
   app.media.root=${APP_MEDIA_ROOT:/opt/diwakae/media}
   ```
   The loopback bind means only nginx can reach Tomcat; if containerizing later, bind `0.0.0.0`
   inside the container instead. The media root defaults to `/opt/diwakae/media` in prod and to
   `./build/media` in dev (`application.properties`), which is inside the git-ignored `build/`.

9. **Build**: `./gradlew clean build` (tests + JAR); the artifact name is pinned to
   `build/libs/diwakae.jar` via `bootJar { archiveFileName = 'diwakae.jar' }`. The `verifyBootJar`
   task (wired into `check`) opens the JAR with `zipTree` and fails unless it contains
   `BOOT-INF/lib/spring-boot-flyway-*.jar` plus `BOOT-INF/classes/db/migration/V1..V10`; run it
   directly with `./gradlew bootJar verifyBootJar`.

   Shortcut alternative to Flyway (not recommended): boot once with `ddl-auto=update`, insert
   cities/genres by hand with `psql`, switch back to `validate`. Works once; no migration history.

### Phase 1 — Provision (cloud.co.za panel)

1. Order Linux VPS **LN1** (2 vCPU / 4 GB / 80 GB, R260/m), KVM, Ubuntu **24.04**, root access.
2. Note the free static IP. In the DNS manager add `A` records `diwakae.com` and `www.diwakae.com`
   -> VPS IP. Do not create an `api.` record: the API is only reachable through the frontend origin.
3. Optional Acronis backups (from R249/m) in addition to the pg_dump/media cron in Phase 4. Keep at
   least one offsite copy of database dumps and media archives.

### Phase 2 — Server hardening (first SSH as root)

```bash
apt update && apt upgrade -y
adduser deploy && usermod -aG sudo deploy
rsync --archive --chown=deploy:deploy ~/.ssh /home/deploy/     # key-based login for deploy
apt install -y ufw fail2ban unattended-upgrades
ufw allow OpenSSH && ufw allow 'Nginx Full' && ufw enable
printf 'PermitRootLogin no\nPasswordAuthentication no\n' > /etc/ssh/sshd_config.d/99-hardening.conf
systemctl restart ssh
timedatectl set-timezone UTC
# 1-2 GB swap (needed on the 2 GB plan, optional on 4 GB)
fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
echo '/swapfile none swap sw 0 0' >> /etc/fstab
```

Re-login as `deploy` for the remaining phases.

### Phase 3 — Install the runtime stack

```bash
sudo apt install -y openjdk-21-jre-headless postgresql nginx certbot python3-certbot-nginx
java -version    # expect 21
```

### Phase 4 — PostgreSQL

Production currently runs PostgreSQL 18.6, as installed by the Phase 3 `apt install` command. Verify
the server version first:

```bash
sudo -u postgres psql -c "SELECT version();"
```

Create the role and database:

```bash
sudo -u postgres psql -c "CREATE ROLE diwakae LOGIN PASSWORD '<strong-password>';"
sudo -u postgres createdb -O diwakae diwakae
psql "postgresql://diwakae:<strong-password>@localhost:5432/diwakae" -c 'select 1'
```

- Keep the default localhost-only binding; UFW never opens 5432.
- Optional 4 GB tuning: `shared_buffers=1GB`, `effective_cache_size=3GB`, `work_mem=16MB`.
- **Backups** — `/etc/cron.daily/diwakae-backup` (executable):

  ```sh
  #!/bin/sh
  set -e
  mkdir -p /var/backups/diwakae
  sudo -u postgres pg_dump -Fc diwakae > "/var/backups/diwakae/diwakae-$(date +%F).dump"
  # Event images are part of the data: archive the media tree next to the database dump.
  tar -czf "/var/backups/diwakae/media-$(date +%F).tar.gz" -C /opt/diwakae media
  find /var/backups/diwakae -name '*.dump' -mtime +14 -delete
  find /var/backups/diwakae -name 'media-*.tar.gz' -mtime +14 -delete
  ```

  Add a weekly offsite copy (`rclone` or scp) of both the dumps and the media archives, and perform
  a test restore before go-live. A database-only backup is incomplete once events have images.

- **Media growth**: every uploaded image produces the 480/960/1600 px JPEG variants, so
  `/opt/diwakae/media` only grows. Monitor `df -h /opt` and `du -sh /opt/diwakae/media`, alert well
  before the 80 GB disk fills, and keep an offsite copy for disaster recovery.
- **Image deletion is DB-first; file cleanup is best-effort.** Removing an image commits the
  `event_images` row delete first, then `diwakae-event` deletes the 480/960/1600 px variant files.
  If the filesystem delete fails the failure is logged
  (`Could not delete event image files for ...; database work has already completed`), the database
  work is **not** rolled back, and the API still returns 204 — so a rare orphaned variant file can
  remain on disk after an otherwise successful delete. `ON DELETE CASCADE` removes `event_images`
  rows but never the files. Periodic cleanup is manual: compare the `<uuid>` file prefixes under
  `/opt/diwakae/media/events/<id>/` with the `object_key` values in `event_images`, and remove
  variants whose key no longer has a row.

### Phase 5 — Deploy the JAR + systemd service

```bash
sudo adduser --system --group --home /opt/diwakae diwakae
sudo install -o diwakae -g diwakae -m 644 diwakae.jar /opt/diwakae/diwakae.jar
sudo install -d -o diwakae -g diwakae -m 755 /opt/diwakae/media
sudo mkdir -p /etc/diwakae && sudo touch /etc/diwakae/diwakae.env && sudo chmod 600 /etc/diwakae/diwakae.env
```

`/etc/diwakae/diwakae.env`:

```ini
SPRING_PROFILES_ACTIVE=prod
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/diwakae
SPRING_DATASOURCE_USERNAME=diwakae
SPRING_DATASOURCE_PASSWORD=<strong-password>
APP_JWT_SECRET=<openssl rand -base64 48>
APP_MEDIA_ROOT=/opt/diwakae/media
APP_WEB_BASE_URL=https://diwakae.com
MAIL_FROM=no-reply@lehlo.co.za
MAIL_INBOX=dev@lehlo.co.za
SPRING_MAIL_HOST=smtp.mail.me.com
SPRING_MAIL_PORT=587
SPRING_MAIL_USERNAME=<iCloud account, e.g. dev@lehlo.co.za>
SPRING_MAIL_PASSWORD=<apple app-specific password>
```

**`SPRING_PROFILES_ACTIVE=prod` is mandatory.** The application has no default profile: a config
class in `co.za.diwakae.config` (`ActiveProfileGuard`) aborts startup with
`No Spring profile is active. Set SPRING_PROFILES_ACTIVE to 'dev' or 'prod' before starting ...`
when none is active, before the web server serves a request. Losing this line does not fall back to
H2 any more — it stops the service, which is what `systemctl status diwakae` and the startup log
will show.

Mail notes:

- The relay is the Apple iCloud custom-domain relay for `lehlo.co.za`: `smtp.mail.me.com`, port
  **587**, STARTTLS. `SPRING_MAIL_PASSWORD` is an **app-specific password** generated at
  <https://appleid.apple.com> (Sign-In and Security -> App-Specific Passwords), never the Apple ID
  password and never committed.
- Port 587 is the only outbound SMTP port the VPS provider leaves open. **465 and 25 are blocked**,
  so do not "simplify" the config to implicit TLS on 465 or plaintext on 25 — both would hang and
  then fail.
- `SPRING_MAIL_USERNAME`/`SPRING_MAIL_PASSWORD` have no defaults: a prod boot without them fails
  fast instead of silently dropping verification mail. The host and port do default
  (`smtp.mail.me.com`, `587`).
- Timeouts are finite (`mail.smtp.connectiontimeout=5000`, `mail.smtp.timeout=3000`,
  `mail.smtp.writetimeout=5000`); JavaMail's infinite defaults would pin a request thread on an
  unresponsive relay.
- `APP_WEB_BASE_URL` is the origin used in the verification link
  (`{APP_WEB_BASE_URL}/verify-email?token=...`); `MAIL_FROM` is the envelope sender. Neither is a
  secret.
- `MAIL_INBOX` is the site inbox that receives a notification for every contact-form submission
  (`app.mail.inbox`, default `dev@lehlo.co.za`). The default is committed on purpose — a forgotten
  env var must still route to a monitored mailbox — but set it explicitly in the env file so the
  destination is visible during a deploy review.
- The owner has **not** yet confirmed a live send: treat the first real verification mail as an
  unproven step and prove it in Phase 7.

`/etc/systemd/system/diwakae.service`:

```ini
[Unit]
Description=Diwakae API
After=network-online.target postgresql.service
Wants=network-online.target postgresql.service

[Service]
User=diwakae
Group=diwakae
WorkingDirectory=/opt/diwakae
EnvironmentFile=/etc/diwakae/diwakae.env
ExecStart=/usr/bin/java -XX:MaxRAMPercentage=60 -jar /opt/diwakae/diwakae.jar
Restart=on-failure
RestartSec=5
SuccessExitStatus=143
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict
ProtectHome=true
ReadWritePaths=/opt/diwakae

[Install]
WantedBy=multi-user.target
```

`/opt/diwakae/media` is the event-image store. It lives under `/opt/diwakae`, so the existing
`ReadWritePaths=/opt/diwakae` already grants the service write access under `ProtectSystem=strict`
— no extra systemd sandbox exception is needed. nginx reads the same directory (Phase 6).

**Media ownership and permissions.** nginx workers run as `www-data` and serve `/media/` straight
from this directory, while the app runs as `diwakae`. The tree must therefore be readable **and
traversable** across users:

- owner/group: `diwakae:diwakae` (`install -d -o diwakae -g diwakae` above);
- directories (including the per-event `events/<id>/` directories the app creates): mode `0755`
  (`rwxr-xr-x`) so `www-data` can traverse them; the app creates them with the default directory
  mode and the parent `/opt/diwakae` is traversable too — check with `namei -l /opt/diwakae/media`;
- variant files (`<uuid>-480.jpg`, `-960.jpg`, `-1600.jpg`): mode `0644` (`rw-r--r--`). The app
  writes them that way deliberately; the JDK temp-file default of `0600` would make every variant
  a 403 for nginx.

If you tighten the app umask or restore media from an archive that lost its modes, re-apply:

```bash
sudo chown -R diwakae:diwakae /opt/diwakae/media
sudo find /opt/diwakae/media -type d -exec chmod 755 {} +
sudo find /opt/diwakae/media -type f -name '*.jpg' -exec chmod 644 {} +
```

Do not "fix" a 403 by running nginx as `diwakae`; keep the service and the web server users
separate and make only the media tree readable.

```bash
sudo systemctl daemon-reload && sudo systemctl enable --now diwakae
journalctl -u diwakae -f    # expect Flyway to apply the outstanding migrations (fresh DB: 10; an existing V1-V4 install: V5, V6, V7, V8, V9, V10), then startup
curl -s http://127.0.0.1:8080/actuator/health   # {"status":"UP"}
```

### Phase 6 — nginx edge (frontend + same-origin API proxy) + TLS

The API is not published on its own hostname. nginx serves the `diwakae.ui` build at
`https://diwakae.com` (and `www.diwakae.com`) and proxies `/api` to the Spring Boot app on
`127.0.0.1:8080`. Because the browser only ever talks to one origin, no CORS configuration is
needed.

Deploy the frontend build to `/home/lehlomela/diwakae-ui-app` (`npm run build` in `diwakae.ui` ->
copy `dist/`). Then:

`/etc/nginx/conf.d/diwakae-limits.conf` — the rate-limit zone must live in the `http` context;
define it once here so the vhost's `limit_req` can reference it:

```nginx
# Rate-limit bucket keyed by client IP: 5 requests/min sustained, state in a 10 MB shared zone
limit_req_zone $binary_remote_addr zone=auth:10m rate=5r/m;
```

`/etc/nginx/sites-available/diwakae` — keep Certbot's `# managed by Certbot` lines untouched
(`certbot renew` only rewrites those). The port-80 block already redirects both hostnames to
HTTPS, so it needs no change:

```nginx
server {
    server_name diwakae.com www.diwakae.com;   # the only public hostnames
    root /home/lehlomela/diwakae-ui-app;      # diwakae.ui build output (dist/)
    index index.html;                          # file served for directory requests

    listen 443 ssl; # managed by Certbot
    ssl_certificate /etc/letsencrypt/live/diwakae.com/fullchain.pem; # managed by Certbot
    ssl_certificate_key /etc/letsencrypt/live/diwakae.com/privkey.pem; # managed by Certbot
    include /etc/letsencrypt/options-ssl-nginx.conf; # managed by Certbot
    ssl_dhparam /etc/letsencrypt/ssl-dhparams.pem; # managed by Certbot

    client_max_body_size 1m;                  # reject request bodies over 1 MB with 413

    # Login/register: rate-limit first (5/min per IP, burst 5), then proxy to the API
    location /api/auth/ {
        limit_req zone=auth burst=5 nodelay;              # 5 quick auth calls allowed, then throttled
        proxy_pass http://127.0.0.1:8080;                 # forward to Spring Boot on loopback
        proxy_set_header Host $host;                      # pass the original hostname
        proxy_set_header X-Real-IP $remote_addr;          # pass the real client IP
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;  # append client to the chain
        proxy_set_header X-Forwarded-Proto $scheme;       # tell the app the client spoke HTTPS
    }

    # Contact form: same 5/min bucket as auth. The app has its own 5/hour per-IP limiter behind
    # this; nginx is the cheaper first line for a public endpoint. Exact match: only POST
    # /api/contact exists, so nothing else inherits the raised body cap.
    location = /api/contact {
        limit_req zone=auth burst=5 nodelay;
        client_max_body_size 64k;                         # the app rejects >16 KiB; 64k is overhead room
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }

    # Event-image upload only: POST /api/events/{id}/images. The app caps one file at 10 MB and
    # the whole request at 12 MB; 13m leaves room for multipart boundaries/headers. This is a
    # regex location, so it overrides the /api/ prefix for this one route and the server-wide
    # 1m limit stays in force everywhere else.
    location ~ ^/api/events/[0-9]+/images/?$ {
        client_max_body_size 13m;
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }

    # Everything else under /api, unthrottled
    location /api/ {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }

    # Event images: root maps /media/<object_key> to /opt/diwakae/media/<object_key>.
    # Keys are immutable (variants are never rewritten), so they can be cached for a year.
    location /media/ {
        root /opt/diwakae;
        sendfile on;
        autoindex off;
        add_header Cache-Control "public, max-age=31536000, immutable";
        add_header X-Content-Type-Options nosniff;
        try_files $uri =404;
    }

    # Public liveness probe only (exact path); everything else under /actuator stays private
    location = /actuator/health { proxy_pass http://127.0.0.1:8080; }
    location /actuator { return 404; }        # the exact match above wins for /actuator/health

    location / {
        try_files $uri $uri/ /index.html;     # SPA fallback for client-side routes
    }
}
```

Notes:
- The `/api/auth/`, `/api/contact`, `/api/`, `/api/events/{id}/images` and `/media/` locations are all
  more specific than `/`, so the SPA fallback cannot swallow API or media routes.
- The image-upload regex location is checked after the prefix locations and wins for that URI,
  which is how the larger body limit stays scoped to uploads; the rest of the server keeps 1m.
- nginx 1.28.3 defaults `proxy_http_version` to `1.0` (becomes `1.1` in 1.29.7); this is fine for
  the app. Add `proxy_http_version 1.1;` to both API locations only if you later configure
  upstream keepalive.
- The backend already matches this edge: `server.forward-headers-strategy=framework`,
  `server.address=127.0.0.1` (`application-prod.properties:10-12`), `/actuator/health` permitted
  (`SecurityConfig.java:166-172`), health the only exposed endpoint (`application.properties:5-6`).
  `app.media.root` is `/opt/diwakae/media` (`application-prod.properties:14-16`), the same tree
  the `/media/` location serves.
- **Do not drop `server.forward-headers-strategy=framework`.** The contact rate limiter keys its
  buckets on the client IP resolved by the framework, and so does request logging. Without this
  setting the app sees only `127.0.0.1`, so every caller shares **one** bucket: five contact
  submissions an hour across the whole site, and one nginx-level `limit_req` bucket too. The same
  applies to any future per-IP logic. If the line is lost, the symptom is "the contact form blocks
  everyone at once", not an error in the log.
- nginx reads the media files itself (it does not proxy them), so `www-data` needs `r-x` on
  `/opt/diwakae` and `/opt/diwakae/media` plus `r` on each `*.jpg`. The app creates directories
  `0755` and variant files `0644` for exactly this reason (Phase 5); a `0600` file or a
  non-traversable directory is served as 403 regardless of this config.
- **You apply these nginx changes**: the deployment process ships only the JAR; it never edits
  `/etc/nginx` or restarts nginx. Review, run `sudo nginx -t`, then reload.

```bash
sudo nginx -t && sudo systemctl reload nginx
sudo certbot --nginx -d diwakae.com -d www.diwakae.com --redirect -m <you>@<domain> --agree-tos -n
sudo certbot renew --dry-run
```

The certificate for `diwakae.com`/`www.diwakae.com` already exists; the certbot command only
confirms it and the dry run proves auto-renewal.

### Phase 7 — First-boot verification

1. Flyway applied V1..V10 (including `event_images`, `venue_profiles`, `venue_images`,
   `email_verification_tokens`, `idx_events_event_date`, `contact_messages`, the required
   `events.venue_profile_id` and the dropped `events.venue_id`) and Hibernate `validate` passed
   (`journalctl -u diwakae`).
2. `curl https://diwakae.com/actuator/health` returns `{"status":"UP"}`; `curl -i https://diwakae.com/actuator/env` returns 404 (only the exact health path is proxied).
3. `curl https://diwakae.com/api/cities` returns 4 cities; `/api/genres` returns 7 genres.
4. Register a VENUE (`POST /api/auth/register`) — MVP2 answers 201 with a message and **no** JWT,
   and mails a verification link. Open the link (or `POST /api/auth/verify` with the token), then
   log in for a token. Create an event with `Authorization: Bearer <token>` and a `genreIds` array,
   then `GET /api/events` shows it.
5. **Mail smoke test** (the one unproven step): the verification mail must arrive from
   `no-reply@lehlo.co.za` through `smtp.mail.me.com:587`. On failure check
   `journalctl -u diwakae` for the logged mail error, confirm the app-specific password and that
   outbound 587 is open (`nc -vz smtp.mail.me.com 587`). Do not switch to 465/25: both are blocked.
   An account whose mail never arrived is recoverable with `POST /api/auth/resend`.
6. Existing accounts (rows that predate V6) are unverified by design — theirs is the same
   resend-then-verify recovery path.
7. Same-origin edge: `https://diwakae.com/` serves the SPA and `/api/...` returns JSON, not `index.html`; no `Access-Control-Allow-Origin` header is involved.
8. Media path and permissions: `/opt/diwakae/media` exists and is writable by `diwakae`. Upload an
   image to the event created in step 4, then prove nginx can read the variant as its own user and
   over HTTPS (replace `<id>`/`<uuid>` with the uploaded values, e.g. from `GET /api/events`,
   which returns each event's `images`, or `ls /opt/diwakae/media/events/<id>/`):

   ```bash
   sudo -u www-data test -r /opt/diwakae/media/events/<id>/<uuid>-480.jpg && echo readable
   curl -sI https://diwakae.com/media/events/<id>/<uuid>-480.jpg
   ```

   Expect `readable`, then HTTP `200` plus `Cache-Control: public, max-age=31536000, immutable`
   and `X-Content-Type-Options: nosniff`. A 403 means `www-data` cannot traverse the directory or
   cannot read the file (directory not `0755`, file still `0600`); fix ownership/modes per Phase 5
   instead of loosening nginx.
9. Contact form: `curl -i -X POST https://diwakae.com/api/contact -H 'Content-Type: application/json'
   -d '{"category":"QUERY","name":"Smoke","email":"you@example.com","message":"Deploy smoke test"}'`
   returns `201`, one row exists in `contact_messages` (`status = 'NEW'`), and the notification
   arrives in `MAIL_INBOX`. A `429` here means the 5/hour limiter already counted this caller and the
   message was **not** stored: wait for the window (state is in-memory and resets on restart) or
   restart the service, then retry once.
10. `sudo reboot` -> app and database return automatically; `systemctl is-enabled diwakae` is
    `enabled`.
11. `ss -ltnp` shows 22/80/443 exposed; Tomcat listens on 127.0.0.1 only.
12. Profile: `journalctl -u diwakae -b | grep 'profile is active'` reports
    `The following 1 profile is active: "prod"`. There is no dev fallback: without
    `SPRING_PROFILES_ACTIVE` in `/etc/diwakae/diwakae.env` the app refuses to start with
    `No Spring profile is active. Set SPRING_PROFILES_ACTIVE to 'dev' or 'prod' before starting`.

### Phase 8 — Updates and rollback

```bash
./gradlew clean bootJar
scp build/libs/diwakae.jar deploy@<ip>:/tmp/diwakae.jar
ssh deploy@<ip> 'sudo cp /opt/diwakae/diwakae.jar /opt/diwakae/diwakae.jar.prev \
 && sudo install -o diwakae -g diwakae -m 644 /tmp/diwakae.jar /opt/diwakae/diwakae.jar \
 && sudo systemctl restart diwakae'
```

- Rollback: copy `diwakae.jar.prev` back and restart (seconds of downtime; acceptable at MVP).
- Always `pg_dump` (and archive `/opt/diwakae/media`) before a release that contains a migration.
  Roll back code, never `flyway clean`; fix forward with a new migration. V5..V9 were additive or
  relaxing (new tables, nullable columns, one index, one dropped UNIQUE), so an older JAR still
  boots against the migrated schema. V10 is the exception: it drops `events.venue_id`, so a JAR
  that still writes that column cannot create events after V10 runs. Restore a pre-V10 dump or fix
  forward; do not ship pre-V5 code with the intent of restoring the pre-MVP2 schema.
- No migration in this repository is reversible and no down-migration exists: restore the dump if
  a release must be undone after data changed.
- Zero-downtime later: two instances + nginx upstream flip, or containerized blue/green.

### Phase 9 — Monitoring and operations

- UptimeRobot/Better Stack HTTP check on `https://diwakae.com/actuator/health` (the only public
  non-`/api` **API** route), alerting to email/phone. `/media/` is public static media served by
  nginx, not an API endpoint; it needs no uptime probe of its own, but the Phase 7 media check
  covers it.
- `journalctl -u diwakae`; cap journald growth (`SystemMaxUse=500M` in `journald.conf`). Alert on
  `Could not delete event image files` — it marks a best-effort delete that left orphan files.
- Alert on mail send failures in `journalctl -u diwakae`. Per the MVP2 decision, a failed
  verification mail does not fail registration: the account exists and `POST /api/auth/resend` is
  the recovery path, so a broken relay looks like "nobody can verify" rather than a 500.
- Disk-space and memory alerts; watch `df -h /opt`, `du -sh /opt/diwakae/media` (images only grow)
  and `/var/backups/diwakae` (daily dumps plus media archives). `unattended-upgrades` for OS patches.
- Orphan cleanup (rare): during disk checks, compare the `<uuid>` file prefixes under
  `/opt/diwakae/media/events/<id>/` with the `event_images.object_key` rows and remove variants
  whose key no longer has a row; files are never removed automatically after a failed best-effort
  delete.
- Dependency patches: Spring Boot 4.1.x, jjwt 0.12.x (Dependabot on the repository).
- JWT secret rotation policy (rotation invalidates all outstanding tokens).
- **Request-body ceiling.** The app refuses any non-multipart body over 64 KB with `413`, rejected
  while the body is still streaming, before it is read in full and before deserialization
  (`app.http.max-request-bytes`, default 65536). Photo uploads are exempt: multipart requests stay
  bounded by `spring.servlet.multipart.*` (10 MB per file, 12 MB per request). If a future endpoint
  needs a larger JSON body, that property is the place to change it — nginx's 1 MB
  `client_max_body_size` is a second, separate ceiling, and the 13m image-upload location is
  unaffected.

### Phase 10 — CI/CD

`.github/workflows/ci.yml` runs on every push and pull request targeting `master`:
`actions/checkout` -> `actions/setup-java` (Temurin 21) -> `gradle/actions/setup-gradle` ->
`./gradlew clean check asciidoctor` (test reports are uploaded on failure). GitHub's runner provides
Docker, so the Testcontainers prod-parity test runs there; without Docker it skips automatically
(see section 7).

**Dependency hygiene in CI.**
- An OWASP Dependency-Check scan runs on every push/PR (official `owasp/dependency-check` image,
  pinned by digest). It fails only on **CVSS 9.0+ (critical)** findings — `--failOnCVSS 9` — so the
  moderate/high findings that already exist do not block merges on day one; lower the threshold as
  they are cleared. Reviewed false positives go in `config/dependency-check-suppressions.xml`,
  which the workflow applies automatically once the file exists. The HTML report is uploaded as the
  `dependency-check-report` artifact.
- The scan is deliberately **not** wired into `./gradlew check`: the NVD database download stays in
  CI, so local builds and the deploy build stay offline and fast. If you later prefer the Gradle
  plugin (`org.owasp.dependencycheck`), keep the same CVSS threshold and suppression file.
- The Gradle wrapper download is verified: `distributionSha256Sum` in
  `gradle/wrapper/gradle-wrapper.properties` pins the SHA-256 of `gradle-9.7.1-bin.zip`
  (`acd53f1e…f804d20a`, from <https://gradle.org/release-checksums/>), so a tampered or truncated
  download fails instead of running.
- Dependency updates: `.github/dependabot.yml` is **not in the repository yet**. Add weekly
  `gradle` and `github-actions` updates there; the go-live checklist tracks it.

Deploy automation (later): reuse the same workflow to publish `build/libs/diwakae.jar` and deploy
with `appleboy/scp-action` + `appleboy/ssh-action` using a dedicated deploy SSH key stored in
GitHub Secrets. Runtime secrets stay only in `/etc/diwakae/diwakae.env` on the server. Docker path:
build image in CI, push to GHCR, `docker compose pull && docker compose up -d` on the VPS.

### Phase 11 — Docker Compose variant (if option B chosen)

- Multi-stage Dockerfile: build stage `eclipse-temurin:21-jdk` + `./gradlew bootJar` (or build in
  CI), runtime `eclipse-temurin:21-jre` running the JAR.
- Compose services: `api` (env file, `ports: 127.0.0.1:8080:8080`), `postgres:18` (named volume
  `pgdata`, healthcheck), reverse proxy with TLS (Caddy automatic TLS or nginx + certbot).
- Override `server.address=0.0.0.0` inside the container.
- Persist event media in a named volume mounted at `/opt/diwakae/media`, and mount the same volume
  read-only into the proxy for `/media/`; otherwise images vanish when the API container is replaced.
- Backups via `docker exec pg_dump` cron plus a media-volume archive, or keep PostgreSQL native and
  containerize only the API.

## 5. Security and go-live checklist

- [ ] `APP_JWT_SECRET` is a real random 48-byte value, never the committed placeholder; env file
      is `chmod 600`
- [ ] `SPRING_PROFILES_ACTIVE=prod` set — **mandatory**: the app refuses to start without an active
      profile (`ActiveProfileGuard`), so a missing value now fails the service instead of silently
      running on H2 and losing data on restart
- [ ] `flyway_schema_history` has 10 rows after first boot (V1 baseline, V2 seed, V3 email
      normalization, V4 event images, V5 venue profiles, V6 email verification, V7 event-date
      index, V8 contact messages, V9 multi-venue profile, V10 required venue profile); confirm with
      `psql "$SPRING_DATASOURCE_URL" -c 'select version, success from flyway_schema_history;'`
- [ ] Mail env vars set and proven: `SPRING_MAIL_HOST=smtp.mail.me.com`, `SPRING_MAIL_PORT=587`,
      `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` (Apple **app-specific** password),
      `MAIL_FROM=no-reply@lehlo.co.za`, `APP_WEB_BASE_URL=https://diwakae.com`; one verification
      mail actually received (Phase 7 step 5). Port 465/25 are blocked — do not switch
- [ ] `MAIL_INBOX` set (default `dev@lehlo.co.za`) so contact-form notifications reach the site
      inbox; a submission lands in `contact_messages` even when mail fails
- [ ] Rate limiting on the public contact form: nginx `limit_req` on `/api/contact` plus the app's
      per-IP limiter, which is only per-caller while `server.forward-headers-strategy=framework`
      survives in `application-prod.properties`
- [ ] No `verified_at` backfill applied: pre-MVP2 accounts stay unverified by owner decision and
      recover with `POST /api/auth/resend` then `POST /api/auth/verify`. Confirm with
      `psql "$SPRING_DATASOURCE_URL" -c 'select count(*) from users where verified_at is null;'`
- [ ] Security permits the MVP2 public routes (`POST /api/auth/verify`, `POST /api/auth/resend`,
      `POST /api/contact`, `GET /api/events/{id}`) and `PATCH` is in the CORS allowed methods —
      owned by `diwakae-security`, verify by smoke test rather than by editing it here
- [ ] PostgreSQL bound to localhost, dedicated least-privilege user, strong password
- [ ] UFW on (22/80/443 only), fail2ban active, root/password SSH disabled
- [ ] TLS everywhere with auto-renew (`certbot renew --dry-run` passes); HTTP -> HTTPS redirect
- [ ] Frontend and API share one origin (`diwakae.com`); no `api.` DNS record; only the exact
      `/actuator/health` **API** path is public (the rest of `/actuator` returns 404), while
      `/media/` is public static media served by nginx and is not an API endpoint
- [ ] Actuator exposes only `health`; the H2 console exists only under
      `SPRING_PROFILES_ACTIVE=dev` (`application-dev.properties:8` enables it,
      `application-prod.properties:8` disables it). The live filter chain carries no console rule:
      every response gets `X-Frame-Options: DENY`, and `SAMEORIGIN` appears only in dev. In prod
      `/h2-console/**` has no rule of its own, so it is authenticated like any other unmapped path
      and answers **401** (not 404). Never set `spring.h2.console.enabled=true` in
      `application-prod.properties` or a prod environment variable: the missing chain rule is
      defence in depth, not permission to enable the console
- [ ] nginx `limit_req` zone defined (`conf.d/diwakae-limits.conf`) and applied to `/api/auth/*`
      (brute force); server body cap stays 1m with only the image-upload route at 13m
- [ ] `/opt/diwakae/media` exists, is owned by `diwakae:diwakae`, and `/media/` is served from it
      with immutable caching + `nosniff`; the service can write there under systemd
      (`ReadWritePaths`)
- [ ] Media permissions verified: directories `0755` (traversable), variant files `0644`, and
      `www-data` can read a real variant (`sudo -u www-data test -r
      /opt/diwakae/media/events/<id>/<uuid>-480.jpg`) and fetch it over HTTPS with 200
- [ ] Best-effort file deletes understood: a failed filesystem delete is logged, the row is not
      rolled back and the API still returns 204; orphaned variants need periodic cleanup
- [ ] No stack traces leaked on 500s (generic handler exists; Spring defaults are safe)
- [ ] CI dependency checks live: the OWASP Dependency-Check scan is green at `--failOnCVSS 9`
      (critical findings only) and its report artifact is uploaded; `distributionSha256Sum` is set in
      `gradle/wrapper/gradle-wrapper.properties`, so a tampered Gradle wrapper download fails
- [ ] `.github/dependabot.yml` added with weekly `gradle` and `github-actions` updates —
      **outstanding**: the file is not in the repository yet, so dependency bumps are still manual
- [ ] Daily database dump **and media archive** + offsite copy + **restore tested**
- [ ] Uptime, disk and media-growth monitoring live
- [ ] Smoke test: reboot recovery, register/verify/login/create event (and upload an image when
      available)

## 6. Cost estimate (cloud.co.za)

| Item | Cost |
|---|---|
| LN0 1 vCPU / 2 GB / 40 GB (minimum) | R130/m |
| LN1 2 vCPU / 4 GB / 80 GB (recommended) | R260/m |
| Acronis backups (optional, from) | R249/m |
| Domain (typical) | ~R100–200/year |
| TLS (Let's Encrypt) | R0 |
| **MVP total** | **~R260–510/m + domain** |

## 7. Current deployment strategies mapped to this app

- **12-factor configuration**: already satisfied — prod config is injected via environment
  variables (`SPRING_*` including `SPRING_MAIL_*`, `APP_JWT_SECRET`, `APP_MEDIA_ROOT`,
  `APP_WEB_BASE_URL`, `MAIL_FROM`, `MAIL_INBOX`; CORS is not part of prod because the edge is
  same-origin).
- **Immutable, versioned artifacts**: ship a JAR (or image) per release; never edit code on the
  server.
- **Dev/prod parity**: H2 dev vs PostgreSQL prod is the weak spot; Flyway migrations close the
  schema gap and `validate` protects prod. The prod-parity test
  `ProductionProfileIntegrationTest` boots the real `prod` profile against a `postgres:18`
  Testcontainers container and checks Flyway history (V1..V10), the event-image, venue-profile,
  email-verification and contact-message schema, the event-date index, the required
  `events.venue_profile_id`, seeded
  cities/genres, actuator health, the H2 console not being served in prod, role-protected event
  creation and CORS. The console is not part of the API surface: it belongs neither in
  `src/docs/API.md` nor in the REST Docs snippets.
  It skips automatically when Docker is unavailable (as on a plain dev workstation) and runs on the
  Docker-enabled GitHub Actions runner via `.github/workflows/ci.yml`; `verifyBootJar` additionally
  fails the build if the deployed JAR lacks the Flyway auto-configuration or migrations.
- **Local media storage**: event images are files on the VPS (`/opt/diwakae/media`), with only
  metadata in PostgreSQL; nginx serves the variants directly and the directory is included in the
  backup job. Variants are written `0644` into `0755` directories so the `www-data` nginx workers
  can read them, and image deletion is DB-first with best-effort file cleanup (failures leave
  logged orphans, never a rolled-back row). This is the simple MVP choice but ties media to one
  host — move to object storage (e.g. S3-compatible) before running multiple app instances or
  needing offsite durability.
- **Reproducible builds and CI/CD**: the Gradle wrapper pins 9.7.1; GitHub Actions
  (`.github/workflows/ci.yml`) builds, tests (`check`, including `verifyBootJar`) and renders the
  docs on every push/PR to `master`. Deploy automation can be layered on the same workflow.
- **Progressive delivery**: restart-with-rollback now; blue/green or canary once a second instance
  or containers exist.
- **Managed vs self-hosted**: self-hosted VPS is the right trade at MVP scale; managed SA-region
  services (AWS Cape Town, Azure South Africa, GCP Johannesburg) are the growth path.
- **Observability**: actuator health + external uptime monitoring + journald is the minimum viable
  set; add metrics later if needed.

### Local prod-parity runs need a container runtime

`ProductionProfileIntegrationTest` starts a `postgres:18` container through Testcontainers, so it
needs a running container runtime. Rootless Podman is what this machine uses; the socket is not
discovered on its own, so pass it inline:

```bash
DOCKER_HOST=unix:///run/user/$(id -u)/podman/podman.sock TESTCONTAINERS_RYUK_DISABLED=true \
  ./gradlew test --tests '*ProductionProfileIntegrationTest*'
```

- Without a runtime the test is **skipped, not passed**: a skipped run means the prod path was not
  tested. Check `build/test-results/test/TEST-co.za.diwakae.deploy.ProductionProfileIntegrationTest.xml`
  for `skipped="1"`. CI runs `docker info` before the build so a skip cannot masquerade as a pass there.
- `systemctl --user is-active podman.socket` must report `active`. Podman is socket-activated, so it
  idles at zero memory until the test connects; no daemon has to be kept running.
- `TESTCONTAINERS_RYUK_DISABLED=true` stops Testcontainers from launching its Ryuk reaper container,
  which does not work under rootless Podman without extra socket mounts. Clean up after a killed run
  with `podman ps -a` and `podman rm -f <id>`.
- `ProdMailHealthPropertiesTest` is the mail-health guard that runs with no runtime at all, so a
  plain workstation still catches a re-enabled mail probe in `application-prod.properties`.

## 8. References

- cloud.co.za Linux VPS (specs, options, backups): <https://cloud.co.za/cloud-servers/>
- Fly.io regions (`jnb`, managed-Postgres availability): <https://fly.io/docs/reference/regions/>
- Spring Boot 4.1.1 documentation: <https://docs.spring.io/spring-boot/4.1.1/index.html>
- Spring Boot 4.1.1, running behind a reverse proxy (`server.forward-headers-strategy`):
  <https://docs.spring.io/spring-boot/4.1.1/how-to/webserver.html#howto.webserver.use-behind-a-proxy-server>
- Spring Boot 4.1.1, actuator endpoints (exposure and security defaults):
  <https://docs.spring.io/spring-boot/4.1.1/reference/actuator/endpoints.html>
- Spring Boot 4.1.1, health endpoint API (`show-details` controls component detail):
  <https://docs.spring.io/spring-boot/4.1.1/api/rest/actuator/health.html>
- Spring Boot 4.1.1, sending email (`JavaMailSender` is only created when `spring.mail.host` is set;
  the documented finite-timeout settings):
  <https://docs.spring.io/spring-boot/4.1.1/reference/io/email.html>
- Spring Boot 4.1.1, common application properties (`spring.mail.*`, `spring.mail.properties[*]`):
  <https://docs.spring.io/spring-boot/4.1.1/appendix/application-properties/index.html>
- Spring Boot 4.1.1, `MailProperties` Javadoc:
  <https://docs.spring.io/spring-boot/4.1.1/api/java/org/springframework/boot/mail/autoconfigure/MailProperties.html>
- Apple iCloud Mail SMTP submission facts (`smtp.mail.me.com:587`, STARTTLS, app-specific password):
  <https://support.apple.com/en-us/102525>
- nginx `limit_req` (rate limiting): <https://nginx.org/en/docs/http/ngx_http_limit_req_module.html>
- nginx `proxy` module (`proxy_pass`, `proxy_set_header`):
  <https://nginx.org/en/docs/http/ngx_http_proxy_module.html>
- nginx serving static content (`root`, `sendfile`, `autoindex`):
  <https://docs.nginx.com/nginx/admin-guide/web-server/serving-static-content/>
- metadata-extractor (EXIF orientation): <https://github.com/drewnoakes/metadata-extractor>
- Certbot nginx plugin: <https://eff-certbot.readthedocs.io/en/stable/using.html#nginx>
- Flyway: <https://documentation.red-gate.com/flyway>
- The Twelve-Factor App: <https://12factor.net>

## 9. Decisions

Recommended defaults; confirm or change before executing.

| Decision | Default | Alternatives |
|---|---|---|
| Hosting path | VPS + systemd + native PostgreSQL 18.6 (cloud.co.za LN1, Ubuntu 24.04) | VPS + Docker Compose; Fly.io `jnb`; hyperscaler SA region |
| Pre-flight repo changes | Flyway V1 baseline + V2 seed + V4 event images + V5 venue profiles + V6 email verification + V7 event-date index + V8 contact messages + V9 multi-venue profile + V10 required venue profile + actuator + forward-headers + loopback bind + multipart/media config + mail starter/config | Actuator only with manual schema; one-time `ddl-auto=update` + manual seed |
| Outbound mail | Apple iCloud custom-domain relay: `smtp.mail.me.com:587`, STARTTLS, app-specific password from the environment, finite timeouts; no dev sender at all | A dedicated provider (Resend/Postmark/Mailgun/SES) with SPF/DKIM on `lehlo.co.za` — revisit if iCloud throttling or deliverability becomes a problem |
| Existing accounts after V6 | `users.verified_at` stays NULL (no backfill): every pre-MVP2 account re-verifies via resend + verify | Backfilling `verified_at = now()` for existing rows (the older recommendation in `mvp2-specification.md`) — rejected by the owner |
| Event-image storage | Local disk under `/opt/diwakae/media` (3 image positions, JPEG 480/960/1600 px variants, files `0644` / dirs `0755` for `www-data`); metadata in `event_images`; nginx serves `/media/` with immutable caching; delete is DB-first with best-effort file cleanup | S3-compatible object storage once there are multiple app instances or offsite durability is required |
| Domain/TLS | Single `diwakae.com` (+ `www`) edge with Let's Encrypt: nginx serves the frontend and proxies `/api` same-origin; the API has no public hostname and needs no CORS; exact `/actuator/health` stays public for monitoring | IP-only (unsuitable for real users); separate `api.` hostname (rejected: API must not be public) |
| Database backups | Daily `pg_dump` cron + media archive + weekly offsite + tested restore | Acronis add-on; both |
