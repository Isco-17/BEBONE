# BEBONE Backend — Milestone 5 Procurement & Supplier Management

Java 21, Spring Boot 3.5.7, PostgreSQL 17, Flyway, Maven (`./mvnw`), modular monolith. Extends the Milestone 3 security/catalogue and Milestone 4 warehouse/inventory baseline.

## Implemented

- **M3 foundation**: stateless HS256 JWT, rotating hashed refresh tokens, BCrypt(12), login rate limiting, RBAC and location scope, users/roles/permissions, locations/warehouses, categories/UOMs/products, append-only audit events, OpenAPI, Actuator health.
- **M4 warehouse & inventory**: warehouse and storage-location master data, warehouse VIEW/OPERATE access, append-only immutable stock ledger, receipts/issues/transfers/returns/adjustments/reversals/counts, pessimistic-locked balances, negative-stock rejection, `Idempotency-Key`, reconciliation and permission-scoped reports with CSV. Completed M4 additions: batch/lot and expiry tracking with FEFO allocation, quarantine/release, lot-aware balances/movements/reconciliation/reports and GRN propagation; product-specific UOM conversion rules; controlled opening balances; transfer/count request-approve/reject/cancel workflows with SoD and approval events; warehouse threshold CRUD; zero-balance low-stock visibility; mandatory source reference and lot validation; MST-004 product deactivation guard.
- **M5.1 Supplier management**: unique supplier code and case-insensitive unique business/tax identifier, search, activate/deactivate, supplier-product links (supplier product code, lead time, preferred flag), audit events.
- **M5.2 Purchase requisitions**: header/lines, draft/submit/approve/reject/return, strict no self-approval (including administrators), stage-tagged approval history.
- **M5.3 Purchase orders**: unique `PO` references, server-side operating currency and configured tax calculation, line status tracking (`OPEN`/`PARTIALLY_RECEIVED`/`RECEIVED`/`CANCELLED`), approve/reject/issue/amend/reapprove/close/cancel, authorised direct purchase, high-value approval threshold, controlled amendment (reason + reapproval, cannot reduce below received), outstanding quantities.
- **M5.4 Goods receiving**: `GRN` header/lines, warehouse OPERATE scope, delivered/accepted/rejected separation with rejection reasons, supplier delivery and invoice references, `lotId`/`lotNumber`/`expiryDate` lot propagation into the M4 ledger, submit/post/reject, authorised over-delivery override, posted-GRN immutability and compensating reversal.
- **M5.5 Inventory integration**: atomic GRN posting to the M4 ledger with only accepted quantities converted to product base UOM (`conversion_factor_to_base` + dimension check), `Idempotency-Key` duplicate-posting protection, pessimistic PO-row and line locking against concurrent over-receipt.
- **M5.6 Reports and audit**: open/overdue POs, supplier history (ordered and received value), warehouse-scoped receipt summaries, outstanding quantities, approval-history API (`/api/v1/procurement/approval-events`) and append-only audit events.
- **M5.7 Quality**: 62 automated tests (unit, integration, authorisation, concurrency, immutability, audit, DB constraints), synthetic demo dataset/script, OpenAPI docs and acceptance pack.
- **M6 Sales & customer management**: customer master data (unique code/tax identifier, search, activate/deactivate), price lists and effective-dated product prices with overlap protection and quote API, sales orders (draft/submit/approve/reject/return/cancel/fulfill/close) with server-side totals, price snapshot, stock-availability checks, separation of duties, warehouse-scoped access, audit/approval history, and sales reports.

Migrations `V1`–`V11` under `src/main/resources/db/migration`; `ddl-auto: validate` (no Hibernate auto-update). CI in `.github/workflows/ci.yml` runs `./mvnw -B verify`.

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
`POSTGRES_PORT`, `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `SERVER_PORT`, `BEBONE_JWT_SECRET` (required in `prod`), `BEBONE_ISSUER`, `BEBONE_ACCESS_TOKEN_TTL`, `BEBONE_REFRESH_TOKEN_TTL`, `BEBONE_CORS_ORIGINS`, `BEBONE_LOGIN_RATE_LIMIT`, `BEBONE_BOOTSTRAP_ADMIN_ENABLED/USERNAME/PASSWORD/NAME`, `BEBONE_PROCUREMENT_CURRENCY`, `BEBONE_PROCUREMENT_TAX_RATE`, `BEBONE_PROCUREMENT_HIGH_VALUE_THRESHOLD`, `BEBONE_PROCUREMENT_ALLOW_DIRECT_PURCHASE`, `BEBONE_PROCUREMENT_ALLOW_OVER_DELIVERY_OVERRIDE`, `BEBONE_PROCUREMENT_ALLOW_GRN_REVERSAL`.

## API overview
- Public: `GET /actuator/health`, `GET /actuator/info`, `/v3/api-docs`, `/swagger-ui.html`, `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`.
- Sales: `/api/v1/customers`, `/api/v1/price-lists`, `/api/v1/price-lists/{id}/items`, `GET /api/v1/prices/quote`, `/api/v1/sales-orders` (+submit/approve/reject/return/cancel/fulfill/close), `/api/v1/reports/sales/orders|by-customer|by-product`.
- Auth: `GET /api/v1/auth/me`, `POST /api/v1/auth/logout`.
- Admin: `/api/v1/users`, `/api/v1/roles`, `/api/v1/locations`, `/api/v1/warehouses`, `PATCH /api/v1/warehouses/{id}/status`.
- Warehouse access & locations: `GET|POST /api/v1/warehouses/{id}/locations`, `PATCH /api/v1/warehouses/{id}/locations/{locId}/status`, `GET|POST /api/v1/warehouses/{id}/users`, `DELETE /api/v1/warehouses/{id}/users/{userId}`, `GET|PUT|DELETE /api/v1/warehouses/{id}/products/{productId}/low-stock-threshold`.
- Catalogue: `/api/v1/categories`, `/api/v1/units-of-measure` (supports `conversionFactorToBase` with matching `dimension`), `/api/v1/products`, `GET|POST /api/v1/products/{productId}/uom-conversions`, `POST /api/v1/products/{productId}/uom-conversions/{conversionId}/deactivate`.
- Inventory: `GET /api/v1/inventory/balances`, `GET /api/v1/inventory/movements`, `GET /api/v1/inventory/movements/{id}`, `GET|POST /api/v1/inventory/lots`, `POST /api/v1/inventory/lots/{id}/quarantine`, `POST /api/v1/inventory/lots/{id}/activate`, `GET /api/v1/inventory/approval-events`, `POST /api/v1/inventory/receipts`, `POST /api/v1/inventory/opening-balances`, `POST /api/v1/inventory/issues`, `POST|GET /api/v1/inventory/transfers`, `POST /api/v1/inventory/transfers/requests`, `POST /api/v1/inventory/transfers/{id}/submit|approve|reject|cancel`, `POST /api/v1/inventory/adjustments`, `POST /api/v1/inventory/returns`, `POST /api/v1/inventory/movements/{id}/reverse`, `POST|GET /api/v1/inventory/counts`, `POST /api/v1/inventory/counts/{id}/submit|post|reject|cancel`, `GET /api/v1/inventory/reconciliation`. Balances, movements and reports accept `lotId`; movements and movement history accept `storageLocationId`. All POST endpoints accept `Idempotency-Key`.
- Suppliers: `/api/v1/suppliers` (with `businessIdentifier`), `PATCH /api/v1/suppliers/{id}/status`, `GET|POST /api/v1/suppliers/{id}/products`, `PUT|DELETE /api/v1/suppliers/{id}/products/{productId}`.
- Requisitions: `/api/v1/purchase-requisitions`, `POST /api/v1/purchase-requisitions/{id}/submit`, `/approve`, `/reject`, `/return`.
- Purchase orders: `/api/v1/purchase-orders`, `POST /api/v1/purchase-orders/{id}/submit`, `/approve`, `/reject`, `/issue`, `/amend`, `/close`, `/cancel`.
- Goods receipts: `/api/v1/goods-receipts`, `POST /api/v1/goods-receipts/{id}/submit`, `/post` (accepts `Idempotency-Key`), `/reject`, `/reverse`.
- Approval history: `GET /api/v1/procurement/approval-events` (filter by `documentType`, `documentId`).
- Reports: `GET /api/v1/reports/inventory/stock-on-hand`, `GET /api/v1/reports/inventory/movement-history`, `GET /api/v1/reports/inventory/low-stock` (add `?format=csv`); `GET /api/v1/reports/procurement/open-orders`, `/overdue-deliveries`, `/supplier-history`, `/receipts`, `/outstanding-quantities`.
- Audit: `GET /api/v1/audit-events` (read-only).

### Inventory permissions
| Role | Inventory permissions |
| --- | --- |
| `SYSTEM_ADMINISTRATOR` | `inventory:read`, `inventory:manage` (no stock posting authority) |
| `GENERAL_MANAGER` | `inventory:read`, `inventory:adjust` (adjustments, count variance posting, reversals) |
| `INVENTORY_OFFICER` | `inventory:read`, `inventory:post` (receipts, issues, transfers, returns, counts) |
| `AUDITOR` | `inventory:read` (no mutations) |

Warehouse scope is enforced in backend services: global users may access all warehouses but still need the relevant permission; users without explicit `user_warehouse_access` rows inherit their location scope; once a user has warehouse access rows, only active assigned warehouses (VIEW or OPERATE) are accessible.

### Sales permissions
| Role | Sales permissions |
| --- | --- |
| `SYSTEM_ADMINISTRATOR` | full sales permissions |
| `SALES_OFFICER` | `sales:read`, `sales:customer_manage`, `sales:order` |
| `SALES_MANAGER` | `sales:read`, `sales:price_manage`, `sales:approve` |
| `GENERAL_MANAGER` | `sales:read`, `sales:approve` |
| `INVENTORY_OFFICER` | `sales:read`, `sales:fulfill` |
| `FINANCE_OFFICER` / `AUDITOR` | `sales:read` |

### Procurement permissions
| Role | Procurement permissions |
| --- | --- |
| `SYSTEM_ADMINISTRATOR` | `supplier:read/manage`, `procurement:read/request/approve/manage/receive`, `procurement:direct_purchase`, `procurement:approve_high_value`, `procurement:override` (strict self-approval still enforced) |
| `PROCUREMENT_OFFICER` | `supplier:read/manage`, `procurement:read/request/manage`, `procurement:direct_purchase` |
| `PROCUREMENT_MANAGER` | `supplier:read`, `procurement:read/request/approve` (delegated approval, no direct purchase or stock receiving) |
| `GENERAL_MANAGER` | `supplier:read`, `procurement:read/approve`, `procurement:approve_high_value`, `procurement:override` |
| `INVENTORY_OFFICER` | `procurement:read/receive` (warehouse OPERATE scope required) |
| `FINANCE_OFFICER` / `AUDITOR` | `supplier:read`, `procurement:read` (no mutations) |

`procurement:override` authorises over-delivery overrides and posted GRN reversals; both require a recorded reason and are audited. Warehouse scope is enforced for GRN reads, creation, posting, rejection and reversal.

## Verification
```bash
./mvnw -B verify
```
Integration tests use Testcontainers (`postgres:17`) and are self-contained; Docker daemon must be running.

## Operations and handover
- Milestone 6 demo scenario and synthetic dataset: `docs/M6_DEMO.md`, `docs/m6-demo.sh`
- Milestone 6 acceptance checklist and test report: `docs/M6_ACCEPTANCE.md`
- Milestone 5 demo scenario and synthetic dataset: `docs/M5_DEMO.md`, `docs/m5-demo.sh`
- Milestone 5 acceptance checklist and test report: `docs/M5_ACCEPTANCE.md`
- Backup/restore and known limitations: `docs/OPERATIONS.md`
- Milestone 4 demo script and acceptance: `docs/M4_DEMO.md`, `docs/m4-demo.sh`, `docs/M4_ACCEPTANCE.md`
- Milestone 3 demo script: `docs/DEMO.md`
