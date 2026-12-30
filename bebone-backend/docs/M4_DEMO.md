# Milestone 4 Demo — Warehouse & Inventory Management

Prerequisites: JDK 21, Docker, `./mvnw`, clean PostgreSQL database, `curl` and `python3`. Run from `bebone-backend/`.

## Start the application

```bash
export BEBONE_JWT_SECRET="local-demo-secret-at-least-32-chars"
docker compose up -d db
BEBONE_BOOTSTRAP_ADMIN_ENABLED=true \
BEBONE_BOOTSTRAP_ADMIN_USERNAME=admin \
BEBONE_BOOTSTRAP_ADMIN_PASSWORD='DemoAdmin123!' \
BEBONE_BOOTSTRAP_ADMIN_NAME='Demo Administrator' \
./mvnw spring-boot:run
```

On a fresh database Flyway applies `V1`–`V6`; `GET /actuator/health` returns `UP`; `GET /v3/api-docs` lists the M4 endpoints.

## Repeatable demonstration (Appendix A scenario)

```bash
BASE_URL=http://localhost:8080 ADMIN_USER=admin ADMIN_PASS='DemoAdmin123!' ./docs/m4-demo.sh
```

The script is idempotent only against a clean database (it creates synthetic locations, warehouses, catalogue, users and warehouse assignments). It creates no real business data.

### Synthetic demo dataset created by `docs/m4-demo.sh`
| Record | Values |
| --- | --- |
| Location | `LIRA` (Lira Branch) |
| Warehouses | `MAIN` (Main Warehouse), `DIST` (Distribution Warehouse), storage location `BIN-A1` in `MAIN` |
| Catalogue | Category `WINE`, UOM `BOTTLE`, product `BEB-WINE-001` with low-stock threshold `10` |
| Users | `m4officer` (`INVENTORY_OFFICER`, LOCATION scope `LIRA`, OPERATE access to `MAIN` and `DIST`), `m4manager` (`GENERAL_MANAGER`, GLOBAL), `m4auditor` (`AUDITOR`, GLOBAL) |
| Movements | Opening receipt `100`, issue `15`, transfer `20`, rejected over-issue `999`, approved adjustment `+2` |

### Scenario steps and expected outcome
1. Receipt `100` into `MAIN` → `MAIN = 100`.
2. Issue `15` from `MAIN` → `MAIN = 85`.
3. Transfer `20` from `MAIN` to `DIST` → `MAIN = 65`, `DIST = 20`; two linked ledger movements posted atomically.
4. Attempt issue `999` → `409 INSUFFICIENT_STOCK`; `MAIN` remains `65`.
5. Manager posts adjustment `+2` with reason and `DEMO-ADJ-001` → `MAIN = 67`.
6. Stock-on-hand and movement-history reports show `MAIN = 67`, `DIST = 20` and 5 posted movements; `/api/v1/inventory/reconciliation` returns `discrepancyCount = 0`.

### Additional manual checks
- Duplicate retry: repeat the opening receipt with `Idempotency-Key: demo-opening-receipt` → `409 CONFLICT` naming the original movement reference; balance unchanged.
- Read-only user: `m4auditor` can call `GET /api/v1/inventory/movements` and `GET /api/v1/reports/inventory/low-stock`, but `POST /api/v1/inventory/receipts` returns `403`.
- Separation of duties: `m4officer` cannot post adjustments (`403`); `m4manager` cannot post receipts (`403`); `admin` cannot post stock (`403`) but configures warehouses and access.
- Immutability: `POST /api/v1/inventory/movements/{id}/reverse` (manager) appends a `REVERSAL` movement; original entry stays unchanged; second reversal of the same movement returns `409`.
- CSV export: `GET /api/v1/reports/inventory/stock-on-hand?format=csv`, `.../movement-history?format=csv`, `.../low-stock?format=csv`.

Automated equivalent of the full acceptance suite: `./mvnw -B verify` (36 tests, Testcontainers PostgreSQL 17).
