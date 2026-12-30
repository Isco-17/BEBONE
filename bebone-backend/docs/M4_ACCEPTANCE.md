# Milestone 4 Acceptance & Test Report

Scope: `BEBONE_M4_Workplan.docx` (M4.1–M4.7), requirements `INV-001`, `INV-002`, and Appendix A demonstration scenario. Milestones 1–3 are treated as the approved working baseline; this document records implementation evidence, not external stakeholder sign-off.

## Automated verification

Command (from `bebone-backend/`):
```bash
./mvnw -B verify
```
Result: **BUILD SUCCESS** — 36 tests run, 0 failures, 0 errors, 0 skipped (Testcontainers `postgres:17`, Flyway `V1`–`V6`, Hibernate `ddl-auto: validate`). Surefire reports: `target/surefire-reports/`.

| Test class | Tests | Coverage |
| --- | ---: | --- |
| `com.bebone.inventory.QuantityRulesTest` | 2 | Positive/nonzero/zero quantity rules, signed delta calculation |
| `com.bebone.WarehouseMasterDataIntegrationTest` | 3 | Warehouse CRUD/status, storage locations, low-stock thresholds, audit |
| `com.bebone.StockOperationsIntegrationTest` | 8 | Appendix A scenario, receipts, issues, transfers, returns/dispositions, adjustments, counts, reversals, immutability, idempotency, reconciliation, audit trail, reports and CSV |
| `com.bebone.InventoryAuthorizationIntegrationTest` | 3 | Role permissions, separation of duties, warehouse VIEW/OPERATE access, assignment revocation, transfer two-warehouse access |
| `com.bebone.InventoryConcurrencyIntegrationTest` | 2 | Concurrent oversell prevention, idempotent duplicate posting |
| `com.bebone.AuthenticationIntegrationTest` | 6 | M3 auth regression |
| `com.bebone.AuthorizationIntegrationTest` | 3 | M3 RBAC/location-scope regression |
| `com.bebone.CatalogueAndAuditIntegrationTest` | 2 | M3 catalogue/audit regression |
| `com.bebone.security.PasswordPolicyTest` | 4 | M3 password policy regression |
| `com.bebone.catalog.ProductRequestTest` | 3 | M3 product validation regression |

## Acceptance checklist

| Ref | Requirement / workplan item | Evidence |
| --- | --- | --- |
| M4.1 | Warehouse master data, activate/deactivate, storage locations, warehouse thresholds | `V5__warehouse_inventory_schema.sql`, `WarehouseService`, `WarehouseController`, `WarehouseMasterDataIntegrationTest` |
| M4.2 | Warehouse-scoped access assignments; backend enforcement; assignment revocation | `user_warehouse_access` table, `PermissionGuard`, `InventoryAuthorizationIntegrationTest` |
| M4.3 | Append-only immutable stock ledger with unique references, actor, reason, signed base-UOM delta, status, source reference | `stock_movements` + `bebone_prevent_stock_movement_mutation()` trigger, `StockLedgerService`, immutability test |
| M4.4 | Receipts, issues, atomic transfers, returns with dispositions, authorised adjustments, reversals, stock counts | `StockOperationService`, `StockOperationsIntegrationTest` (Appendix A scenario) |
| M4.5 | Non-negative stock, pessimistic locking/versioned balances, idempotency, reconciliation | `StockBalanceRepository`, `StockLedgerService`, `IdempotencyService`, `InventoryConcurrencyIntegrationTest`, `/api/v1/inventory/reconciliation` |
| M4.6 | Permission-scoped balances/movements, stock-on-hand/low-stock/movement-history reports with CSV, audit events | `InventoryQueryService`, `InventoryReportController`, `AuditService` action `STOCK_MOVEMENT_POSTED` |
| M4.7 | Repeatable synthetic demo dataset, API docs, operations runbook, acceptance report | `docs/m4-demo.sh`, `docs/M4_DEMO.md`, `README.md`, `docs/OPERATIONS.md`, `docs/M4_ACCEPTANCE.md` |
| INV-001 / INV-002 | Inventory tracking and low-stock visibility | Report endpoints, warehouse/product threshold endpoints, `StockOperationsIntegrationTest.lowStockThresholdIsConfigurablePerWarehouseAndReported` |

## Manual demonstration checklist
Run `./docs/m4-demo.sh` against a clean local instance (see `docs/M4_DEMO.md`). Expected: `Main=67`, `Distribution=20`, 5 posted movements, `discrepancyCount=0`, `409 INSUFFICIENT_STOCK` for over-issue, `403` for unauthorised roles, audit events containing actor/reference/reason.

Additional checks:
- Repeat opening receipt with `Idempotency-Key: demo-opening-receipt` → `409 CONFLICT` with original movement reference, balance unchanged.
- Revoke officer's warehouse access → subsequent issue returns `403` (no fallback to location scope once explicit assignments exist).
- Reverse a posted movement as manager → new `REVERSAL` movement appended; second reversal rejected; original movement unchanged.
- `?format=csv` on all three inventory report endpoints returns CSV with HTTP 200.

## Deferred / known issues
See `docs/OPERATIONS.md` ("Known limitations (Milestone 4)"). No blocking M4 defects remain; valuation/costing, approval workflows, procurement/sales/finance integrations, notifications and RLS are out of M4 scope.

## Sign-off
- [ ] Development verification complete (`./mvnw -B verify`, 36/36 passing)
- [ ] Demo scenario witnessed (`docs/m4-demo.sh`)
- [ ] Stakeholder acceptance / Milestone 4 sign-off pending
