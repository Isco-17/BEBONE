# BEBONE Backend — Milestone 3 Foundation

Java 21, Spring Boot 3.5.7, PostgreSQL 17, Flyway, Maven (`./mvnw`).

## Implemented
- Security: stateless HS256 JWT access tokens, rotating SHA-256-hashed refresh tokens, BCrypt(12) passwords, login rate limiting, account lockout, logout/revocation, `/api/v1/auth/**`, `/api/v1/auth/me`.
- RBAC & location scope: 8 seeded roles, 14 seeded permissions, global/location-scoped role assignments, method-level `@PreAuthorize` + `PermissionGuard`, last-active-global-admin protection.
- Master data: locations, warehouses, categories, units of measure, products (no hard delete; deactivate/activate).
- Audit: append-only `/api/v1/audit-events` with actor, correlation ID, action, entity, timestamp, JSONB summary; read-only for `AUDIT:READ`.
- API conventions: `/api/v1`, `{code,message,fields,correlationId,timestamp}` errors, `X-Correlation-Id`, `PageResponse`, OpenAPI at `/swagger-ui.html` and `/v3/api-docs`, Actuator health/info.
- Migrations `V1`–`V4` under `src/main/resources/db/migration`; `ddl-auto: validate`.
- CI: `.github/workflows/ci.yml` runs `./mvnw -B verify`; `Dockerfile` + `compose.yaml` for containerised deployment.
- Tests: 18 passing (unit + Testcontainers PostgreSQL 17 integration).

## Requirements
- JDK 21, Docker Engine / Docker Compose. Maven wrapper `./mvnw` is bundled.

## Quick start
```bash
cp .env.example .env
# set strong BEBONE_JWT_SECRET (min 32 chars) and POSTGRES_PASSWORD in .env
BEBONE_JWT_SECRET="replace-with-at-least-32-random-chars" docker compose up -d db
BEBONE_JWT_SECRET="replace-with-at-least-32-random-chars" ./mvnw spring-boot:run
```
Health: `GET http://localhost:8080/actuator/health`; API docs: `http://localhost:8080/swagger-ui.html`.

### First administrator
Bootstrap is disabled by default. For a clean local/demo database only:
```bash
BEBONE_BOOTSTRAP_ADMIN_ENABLED=true \
BEBONE_BOOTSTRAP_ADMIN_USERNAME=admin \
BEBONE_BOOTSTRAP_ADMIN_PASSWORD='ChangeMe123!' \
BEBONE_BOOTSTRAP_ADMIN_NAME='System Administrator' \
./mvnw spring-boot:run
```
It runs once only when `users` is empty, BCrypt-hashes the password, assigns `SYSTEM_ADMINISTRATOR` (GLOBAL), and writes an audit event. Never enable in production; create the first admin via controlled ops procedure there.

### Environment variables
`POSTGRES_PORT`, `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `SERVER_PORT`, `BEBONE_JWT_SECRET` (required in `prod`), `BEBONE_ISSUER`, `BEBONE_ACCESS_TOKEN_TTL`, `BEBONE_REFRESH_TOKEN_TTL`, `BEBONE_CORS_ORIGINS`, `BEBONE_LOGIN_RATE_LIMIT`, `BEBONE_BOOTSTRAP_ADMIN_ENABLED/USERNAME/PASSWORD/NAME`.

## API overview
- Public: `GET /actuator/health`, `GET /actuator/info`, `/v3/api-docs`, `/swagger-ui.html`, `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`.
- Auth: `GET /api/v1/auth/me`, `POST /api/v1/auth/logout`.
- Admin: `/api/v1/users`, `/api/v1/users/{id}/deactivate|activate|roles`, `/api/v1/roles`, `/api/v1/locations`, `/api/v1/warehouses`.
- Catalogue: `/api/v1/categories`, `/api/v1/units-of-measure`, `/api/v1/products` (`GET`, `POST`, `PUT`, `/{id}/deactivate`, `/{id}/activate`; no `DELETE`).
- Audit: `GET /api/v1/audit-events` (`entityType`, `action`, `actorUsername`, `from`, `to`, `page`, `size`, max 100).

## Verification
```bash
./mvnw -B verify
```
Integration tests use Testcontainers (`postgres:17`) and are self-contained; Docker daemon must be running.

## Operations
- Demo walkthrough: `docs/DEMO.md`
- Backup/restore and known limitations: `docs/OPERATIONS.md`
