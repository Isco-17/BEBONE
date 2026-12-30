# BEBONE Backend — Milestone 4 Warehouse & Inventory Management

Java 21, Spring Boot 3.5.7, PostgreSQL 17, Flyway, Maven (`./mvnw`), modular monolith. Extends the Milestone 3 security and product catalogue baseline.

## Implemented

- **M3 foundation**: stateless HS256 JWT, rotating hashed refresh tokens, BCrypt(12), login rate limiting, RBAC and location scope, users/roles/permissions, locations/warehouses, categories/UOMs/products, append-only audit events, OpenAPI, Actuator health.
- **M4.1 Warehouse/location master data**: warehouse description/address, unique warehouse codes, activate/deactivate (`PATCH /warehouses/{id}/status`), optional storage locations scoped to a parent warehouse, warehouse-scoped low-stock thresholds.
- **M4.2 Warehouse access**: `user_warehouse_access` (VIEW/OPERATE) assigned per user, backend-enforced role + warehouse scope; explicit assignments narrow a user's location scope (and revocation removes access); global-scope users still require inventory permissions.
- **M4.3 Inventory ledger**: append-only `stock_movements` with unique reference, signed `quantity_delta` NUMERIC(18,4), base UOM, source reference, reason, status (`POSTED`/`QUARANTINED`), actor, UTC timestamp, transfer/reversal links; PostgreSQL trigger blocks UPDATE/DELETE.
- **M4.4 Stock operations**: receipts, issues, atomic multi-line transfers (same-warehouse rejected), returns with SELLABLE/DAMAGED/QUARANTINE disposition, authorised signed adjustments, reversal by appending opposite entry, stock counts (DRAFT → SUBMITTED → POSTED variances).
- **M4.5 Balances and controls**: `stock_balances` projection with pessimistic `SELECT ... FOR UPDATE` row locking and `@Version`, negative-stock rejection (`409 INSUFFICIENT_STOCK`), `Idempotency-Key` duplicate-posting protection, ledger/balance reconciliation endpoint.
- **M4.6 Reports and audit**: permission-scoped balances, paginated movement history, stock-on-hand, low-stock (product or warehouse threshold), CSV export, audit events for every warehouse, access, posting and approval action.
- **M4.7 Quality**: 36 automated tests (unit, integration, authorisation, concurrency, immutability, audit), synthetic demo dataset/script, API docs and acceptance evidence.

Migrations `V1`–`V6` under `src/main/resources/db/migration`; `ddl-auto: validate` (no Hibernate auto-update). CI in `.github/workflows/ci.yml` runs `./mvnw -B verify`.

## Requirements
JDK 21, Docker Engine / Docker Compose. Maven wrapper `./mvnw` is bundled.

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
- Admin: `/api/v1/users`, `/api/v1/roles`, `/api/v1/locations`, `/api/v1/warehouses`, `PATCH /api/v1/warehouses/{id}/status`.
- Warehouse access & locations: `GET|POST /api/v1/warehouses/{id}/locations`, `PATCH /api/v1/warehouses/{id}/locations/{locId}/status`, `GET|POST /api/v1/warehouses/{id}/users`, `DELETE /api/v1/warehouses/{id}/users/{userId}`, `PUT /api/v1/warehouses/{id}/products/{productId}/low-stock-threshold`.
- Catalogue: `/api/v1/categories`, `/api/v1/units-of-measure`, `/api/v1/products`.
- Inventory: `GET /api/v1/inventory/balances`, `GET /api/v1/inventory/movements`, `GET /api/v1/inventory/movements/{id}`, `POST /api/v1/inventory/receipts`, `POST /api/v1/inventory/issues`, `POST|GET /api/v1/inventory/transfers`, `POST /api/v1/inventory/adjustments`, `POST /api/v1/inventory/returns`, `POST /api/v1/inventory/movements/{id}/reverse`, `POST|GET /api/v1/inventory/counts`, `POST /api/v1/inventory/counts/{id}/submit`, `POST /api/v1/inventory/counts/{id}/post`, `GET /api/v1/inventory/reconciliation`. All POST endpoints accept `Idempotency-Key`.
- Reports: `GET /api/v1/reports/inventory/stock-on-hand`, `GET /api/v1/reports/inventory/movement-history`, `GET /api/v1/reports/inventory/low-stock` (add `?format=csv` to export).
- Audit: `GET /api/v1/audit-events` (read-only).

### Inventory permissions
| Role | Inventory permissions |
| --- | --- |
| `SYSTEM_ADMINISTRATOR` | `inventory:read`, `inventory:manage` (no stock posting authority) |
| `GENERAL_MANAGER` | `inventory:read`, `inventory:adjust` (adjustments, count variance posting, reversals) |
| `INVENTORY_OFFICER` | `inventory:read`, `inventory:post` (receipts, issues, transfers, returns, counts) |
| `AUDITOR` | `inventory:read` (no mutations) |

Warehouse scope is enforced in backend services: global users may access all warehouses but still need the relevant permission; users without explicit `user_warehouse_access` rows inherit their location scope; once a user has warehouse access rows, only active assigned warehouses (VIEW or OPERATE) are accessible.

## Verification
```bash
./mvnw -B verify
```
Integration tests use Testcontainers (`postgres:17`) and are self-contained; Docker daemon must be running.

## Operations and handover
- Demo scenario and synthetic dataset: `docs/M4_DEMO.md`, `docs/m4-demo.sh`
- Backup/restore and known limitations: `docs/OPERATIONS.md`
- Acceptance checklist, test report and deferred items: `docs/M4_ACCEPTANCE.md`
- Milestone 3 demo script: `docs/DEMO.md`
