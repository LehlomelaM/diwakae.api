# Diwakae API — Deployment Plan

Scope: the Spring Boot backend in this repository (`diwakae`). The React frontend (`diwakae.ui`) is
out of scope except for the CORS origin value it requires on the backend.

Recommended defaults recorded in section 9 (unmanaged Linux VPS on cloud.co.za, systemd deploy,
Flyway + seed + actuator pre-flight, `api.<domain>`). Adjust before executing.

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
| Port 8080; `spring.profiles.default=dev` | `application.properties:3,10` | If `SPRING_PROFILES_ACTIVE=prod` is forgotten, the app boots on in-memory H2 and loses all data on restart |
| Prod requires `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` | `application-prod.properties:3-5` | No defaults; boot fails if unset |
| Production runs PostgreSQL 18.6 | live server (`SELECT version()`; Phase 3 install) | JDBC driver and Flyway are Boot-managed, so no app-side version pin |
| `ddl-auto=validate`; schema from Flyway | `application-prod.properties:6`, `db/migration/` | Baseline V1, seed V2 and email normalization V3 create/evolve the schema; Hibernate `validate` proves code/schema agreement on every boot |
| `import.sql` is dev-only demo data | `import.sql:1-5`, `db/migration/V2__seed_reference_data.sql` | Prod reference data (4 cities, 7 genres) is seeded by Flyway V2; the demo venue/events remain dev-only |
| JWT secret is a committed placeholder | `application.properties:19-20` | Must be overridden via `APP_JWT_SECRET`; rotating it logs everyone out |
| CORS defaults to `http://localhost:5173` | `application.properties:27` | Must set `CORS_ALLOWED_ORIGINS` to the real frontend origin |
| Actuator health endpoint | `build.gradle`, `application.properties` | `GET /actuator/health` is exposed for uptime monitoring and load-balancer probes |
| CI: GitHub Actions build + docs; no Dockerfile | `.github/workflows/ci.yml` | Pushes/PRs to `master` run `./gradlew clean check asciidoctor`, including `verifyBootJar` and the Testcontainers prod-parity test; the artifact is still shipped manually (Phase 8) |
| Stateless JWT auth, CSRF disabled | `config/SecurityConfig.java:29-31` | Horizontal scaling is easy later; `anyRequest().authenticated()` means any new public endpoint (e.g. `/actuator/health`) must be explicitly permitted |

**The schema and seed blockers are closed by the Phase 0 changes already applied in this
repository; external configuration (env vars, secrets, CORS) is still required before the first
production boot.**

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
   (`User`, `Event`, `EventGenre`, `City`, `Genre`):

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

4. **Health endpoint**: add `spring-boot-starter-actuator`; add
   `management.endpoints.web.exposure.include=health` to `application.properties`; permit it in
   `SecurityConfig` (otherwise `anyRequest().authenticated()` answers 401):
   `.requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()`.

5. **Proxy/hardening in `application-prod.properties`**:
   ```properties
   server.forward-headers-strategy=framework
   server.address=127.0.0.1
   ```
   The loopback bind means only nginx can reach Tomcat; if containerizing later, bind `0.0.0.0`
   inside the container instead.

6. **Build**: `./gradlew clean build` (tests + JAR); the artifact name is pinned to
   `build/libs/diwakae.jar` via `bootJar { archiveFileName = 'diwakae.jar' }`. The `verifyBootJar`
   task (wired into `check`) opens the JAR with `zipTree` and fails unless it contains
   `BOOT-INF/lib/spring-boot-flyway-*.jar` plus `BOOT-INF/classes/db/migration/V1..V3`; run it
   directly with `./gradlew bootJar verifyBootJar`.

   Shortcut alternative to Flyway (not recommended): boot once with `ddl-auto=update`, insert
   cities/genres by hand with `psql`, switch back to `validate`. Works once; no migration history.

### Phase 1 — Provision (cloud.co.za panel)

1. Order Linux VPS **LN1** (2 vCPU / 4 GB / 80 GB, R260/m), KVM, Ubuntu **24.04**, root access.
2. Note the free static IP. In the DNS manager add `A` record `api.<yourdomain>` -> VPS IP (and
   later `app.<yourdomain>` for the frontend).
3. Optional Acronis backups (from R249/m) in addition to the pg_dump cron in Phase 4. Keep at least
   one offsite copy of database dumps.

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
  find /var/backups/diwakae -name '*.dump' -mtime +14 -delete
  ```

  Add a weekly offsite copy (`rclone` or scp) and perform a test restore before go-live.

### Phase 5 — Deploy the JAR + systemd service

```bash
sudo adduser --system --group --home /opt/diwakae diwakae
sudo install -o diwakae -g diwakae -m 644 diwakae.jar /opt/diwakae/diwakae.jar
sudo mkdir -p /etc/diwakae && sudo touch /etc/diwakae/diwakae.env && sudo chmod 600 /etc/diwakae/diwakae.env
```

`/etc/diwakae/diwakae.env`:

```ini
SPRING_PROFILES_ACTIVE=prod
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/diwakae
SPRING_DATASOURCE_USERNAME=diwakae
SPRING_DATASOURCE_PASSWORD=<strong-password>
APP_JWT_SECRET=<openssl rand -base64 48>
CORS_ALLOWED_ORIGINS=https://app.<yourdomain>
```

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

```bash
sudo systemctl daemon-reload && sudo systemctl enable --now diwakae
journalctl -u diwakae -f    # expect Flyway "Successfully applied 3 migrations", then startup
curl -s http://127.0.0.1:8080/actuator/health   # {"status":"UP"}
```

### Phase 6 — nginx reverse proxy + TLS

`/etc/nginx/sites-available/diwakae` (add `limit_req_zone $binary_remote_addr zone=auth:10m rate=5r/m;`
to the `http` context, e.g. a file in `conf.d/`, for login throttling):

```nginx
server {
    listen 80;
    server_name api.<yourdomain>;
    location / { return 301 https://$host$request_uri; }
}

server {
    listen 443 ssl;
    server_name api.<yourdomain>;
    client_max_body_size 1m;

    location /api/auth/ {
        limit_req zone=auth burst=5 nodelay;
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }

    location /api/ {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }

    location = /actuator/health {
        proxy_pass http://127.0.0.1:8080;
    }

    location / { return 404; }
}
```

```bash
sudo ln -s /etc/nginx/sites-available/diwakae /etc/nginx/sites-enabled/
sudo nginx -t && sudo systemctl reload nginx
sudo certbot --nginx -d api.<yourdomain> --redirect -m <you>@<domain> --agree-tos -n
sudo certbot renew --dry-run
```

### Phase 7 — First-boot verification

1. Flyway applied V1+V2+V3 and Hibernate `validate` passed (`journalctl -u diwakae`).
2. `curl https://api.<domain>/actuator/health` returns `UP`.
3. `curl https://api.<domain>/api/cities` returns 4 cities; `/api/genres` returns 7 genres.
4. Register a VENUE (`POST /api/auth/register`), log in, create an event with
   `Authorization: Bearer <token>` and a `genreIds` array, then `GET /api/events` shows it.
5. CORS: the frontend origin receives `Access-Control-Allow-Origin`; a disallowed origin does not.
6. `sudo reboot` -> app and database return automatically; `systemctl is-enabled diwakae` is
   `enabled`.
7. `ss -ltnp` shows 22/80/443 exposed; Tomcat listens on 127.0.0.1 only.

### Phase 8 — Updates and rollback

```bash
./gradlew clean bootJar
scp build/libs/diwakae.jar deploy@<ip>:/tmp/diwakae.jar
ssh deploy@<ip> 'sudo cp /opt/diwakae/diwakae.jar /opt/diwakae/diwakae.jar.prev \
 && sudo install -o diwakae -g diwakae -m 644 /tmp/diwakae.jar /opt/diwakae/diwakae.jar \
 && sudo systemctl restart diwakae'
```

- Rollback: copy `diwakae.jar.prev` back and restart (seconds of downtime; acceptable at MVP).
- Always `pg_dump` before a release that contains a migration. Roll back code, never
  `flyway clean`; fix forward with a new migration.
- Zero-downtime later: two instances + nginx upstream flip, or containerized blue/green.

### Phase 9 — Monitoring and operations

- UptimeRobot/Better Stack HTTP check on `https://api.<domain>/actuator/health`, alerting to
  email/phone.
- `journalctl -u diwakae`; cap journald growth (`SystemMaxUse=500M` in `journald.conf`).
- Disk-space and memory alerts; `unattended-upgrades` for OS patches.
- Dependency patches: Spring Boot 4.1.x, jjwt 0.12.x (Dependabot on the repository).
- JWT secret rotation policy (rotation invalidates all outstanding tokens).

### Phase 10 — CI/CD

`.github/workflows/ci.yml` runs on every push and pull request targeting `master`:
`actions/checkout` -> `actions/setup-java` (Temurin 21) -> `gradle/actions/setup-gradle` ->
`./gradlew clean check asciidoctor` (test reports are uploaded on failure). GitHub's runner provides
Docker, so the Testcontainers prod-parity test runs there; without Docker it skips automatically
(see section 7).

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
- Backups via `docker exec pg_dump` cron, or keep PostgreSQL native and containerize only the API.

## 5. Security and go-live checklist

- [ ] `APP_JWT_SECRET` is a real random 48-byte value, never the committed placeholder; env file
      is `chmod 600`
- [ ] `SPRING_PROFILES_ACTIVE=prod` set (otherwise H2 silently loses data on restart)
- [ ] `flyway_schema_history` has 3 rows after first boot (V1 baseline, V2 seed, V3 email
      normalization); confirm with
      `psql "$SPRING_DATASOURCE_URL" -c 'select version, success from flyway_schema_history;'`
- [ ] PostgreSQL bound to localhost, dedicated least-privilege user, strong password
- [ ] UFW on (22/80/443 only), fail2ban active, root/password SSH disabled
- [ ] TLS everywhere with auto-renew (`certbot renew --dry-run` passes); HTTP -> HTTPS redirect
- [ ] `CORS_ALLOWED_ORIGINS` set to the exact frontend origin over HTTPS; no wildcard
- [ ] Actuator exposes only `health`; H2 console disabled in prod
      (`application-prod.properties:8`); note `SecurityConfig` permits `/h2-console/**` if it were
      ever enabled — keep it disabled
- [ ] nginx `limit_req` on `/api/auth/*` (brute force); request body size capped
- [ ] No stack traces leaked on 500s (generic handler exists; Spring defaults are safe)
- [ ] Daily database dump + offsite copy + **restore tested**
- [ ] Uptime monitor and disk alerts live
- [ ] Smoke test: reboot recovery, register/login/create event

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
  variables (`SPRING_*`, `APP_JWT_SECRET`, `CORS_ALLOWED_ORIGINS`).
- **Immutable, versioned artifacts**: ship a JAR (or image) per release; never edit code on the
  server.
- **Dev/prod parity**: H2 dev vs PostgreSQL prod is the weak spot; Flyway migrations close the
  schema gap and `validate` protects prod. The prod-parity test
  `ProductionProfileIntegrationTest` boots the real `prod` profile against a `postgres:18`
  Testcontainers container and checks Flyway history (V1..V3), seeded cities/genres, actuator
  health, the H2 console being off, role-protected event creation and CORS. It skips automatically
  when Docker is unavailable (as on a plain dev workstation) and runs on the Docker-enabled GitHub
  Actions runner via `.github/workflows/ci.yml`; `verifyBootJar` additionally fails the build if
  the deployed JAR lacks the Flyway auto-configuration or migrations.
- **Reproducible builds and CI/CD**: the Gradle wrapper pins 9.7.1; GitHub Actions
  (`.github/workflows/ci.yml`) builds, tests (`check`, including `verifyBootJar`) and renders the
  docs on every push/PR to `master`. Deploy automation can be layered on the same workflow.
- **Progressive delivery**: restart-with-rollback now; blue/green or canary once a second instance
  or containers exist.
- **Managed vs self-hosted**: self-hosted VPS is the right trade at MVP scale; managed SA-region
  services (AWS Cape Town, Azure South Africa, GCP Johannesburg) are the growth path.
- **Observability**: actuator health + external uptime monitoring + journald is the minimum viable
  set; add metrics later if needed.

## 8. References

- cloud.co.za Linux VPS (specs, options, backups): <https://cloud.co.za/cloud-servers/>
- Fly.io regions (`jnb`, managed-Postgres availability): <https://fly.io/docs/reference/regions/>
- Spring Boot 4.1.1 documentation: <https://docs.spring.io/spring-boot/4.1.1/index.html>
- The Twelve-Factor App: <https://12factor.net>

## 9. Decisions

Recommended defaults; confirm or change before executing.

| Decision | Default | Alternatives |
|---|---|---|
| Hosting path | VPS + systemd + native PostgreSQL 18.6 (cloud.co.za LN1, Ubuntu 24.04) | VPS + Docker Compose; Fly.io `jnb`; hyperscaler SA region |
| Pre-flight repo changes | Flyway V1 baseline + V2 seed + actuator + forward-headers + loopback bind | Actuator only with manual schema; one-time `ddl-auto=update` + manual seed |
| Domain/TLS | `api.<yourdomain>` with Let's Encrypt; `CORS_ALLOWED_ORIGINS` set to the real frontend origin | Domain not yet registered; IP-only (unsuitable for real users) |
| Database backups | Daily `pg_dump` cron + weekly offsite + tested restore | Acronis add-on; both |
