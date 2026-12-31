# Milestone 7 Acceptance & Test Report

Scope: `BEBONE_M7.docx` (M7.1–M7.7) covering fulfilment tasks, picking/packing, consignments, dispatch ledger posting, delivery attempts/POD, customer returns, reporting, RBAC/warehouse scope, audit and automated verification.

## Automated verification

Command (from `bebone-backend/`):
```bash
./mvnw -B verify
```
Result: **BUILD SUCCESS** — 80 tests, 0 failures, 0 errors (Testcontainers `postgres:17`, Flyway `V1`–`V13`, Hibernate `ddl-auto: validate`, PMD check).

Targeted M7 verification:
```bash
./mvnw -B -Dtest=DistributionIntegrationTest test
```
Result: **BUILD SUCCESS** — 2 tests, 0 failures. Covers the complete M7 demonstration scenario (fulfilment, short pick, pack, consignment, idempotent dispatch, exactly-once `ISSUE` ledger postings, partial + completion delivery attempts with POD, return receipt/inspection/idempotent restock posting, reports) plus RBAC, warehouse-scope and quantity controls.

Demo verification (live backend against a clean PostgreSQL database with bootstrap admin):
```bash
BASE_URL=http://localhost:8080 ./docs/m7-demo.sh
```
Result: **M7 DEMO PASSED** — synthetic order/consignment/return flow, dispatch retry, restock retry, ledger balances (`balanceA=92.0`, `balanceB=93.0`), POD metadata and reports verified.

| Area | Evidence |
| --- | --- |
| M7.2 Fulfilment queue | `fulfilment_tasks`, `fulfilment_task_lines` (`V13`), `FulfilmentService/Controller`, create/assign/release/pick/pack/cancel, status + warehouse filters, `distribution:manage` / `distribution:read` |
| M7.3 Picking & packing | picked, short and packed quantities validated against remaining order/task quantities; no negative values; shortage approved by business default (see open decisions) |
| M7.4 Consignment & dispatch | `consignments`, `consignment_lines`, unique `consignmentNumber`, carrier/vehicle/driver references, readiness checks, `ConsignmentService.dispatch(...)` posts `StockMovement.Type.ISSUE` transactionally once per line; `Idempotency-Key` + `findExistingResult` protect retries; sales order fulfilled quantities/statuses synced |
| M7.5 Delivery & POD | `delivery_attempts`, `delivery_attempt_lines`, `proof_of_delivery`; append-only attempt history for `SUCCESSFUL`, `PARTIAL`, `FAILED`, `REFUSED`, `RESCHEDULED`; delivered + undelivered reconciliation; POD metadata and evidence reference with scoped read access; no public file URLs |
| M7.6 Returns | `return_cases`, `return_case_lines`; receive separately from request; inspect/disposition; only `RESTOCK` approved quantities posted via `StockMovement.Type.RETURN` with `SELLABLE` disposition; `Idempotency-Key` on `/post`; quarantine/reject never increase available stock |
| M7.7 Reporting, audit & security | `/api/v1/reports/distribution/dispatches` (date/warehouse/status), `/exceptions`, `/returns`; `distribution_audit_events` + hash-chained `audit_events` (`DISTRIBUTION_*` actions); warehouse scope enforced server-side on every read/write |

## API surface
- Fulfilment: `/api/v1/fulfilment/tasks` + `/{id}/assign|release|pick|pack|cancel`
- Consignments: `/api/v1/consignments` + `/{id}/ready|dispatch|cancel|close`
- Delivery: `/api/v1/consignments/{consignmentId}/delivery-attempts`, `/proofs-of-delivery`
- Returns: `/api/v1/returns` + `/{id}/receive|inspect|post|close`
- Reports: `/api/v1/reports/distribution/dispatches|exceptions|returns`
- OpenAPI: `/v3/api-docs`, `/swagger-ui.html`

## Permissions (V13)
- `distribution:read`: `SYSTEM_ADMINISTRATOR`, `GENERAL_MANAGER`, `INVENTORY_OFFICER`, `SALES_OFFICER`, `AUDITOR`, `SALES_MANAGER`
- `distribution:manage`: `SYSTEM_ADMINISTRATOR`, `GENERAL_MANAGER`, `INVENTORY_OFFICER`
- `distribution:dispatch`: `SYSTEM_ADMINISTRATOR`, `GENERAL_MANAGER`, `INVENTORY_OFFICER`
- `distribution:deliver`: `SYSTEM_ADMINISTRATOR`, `INVENTORY_OFFICER`
- `distribution:return`: `SYSTEM_ADMINISTRATOR`, `INVENTORY_OFFICER`
- `distribution:return_post`: `SYSTEM_ADMINISTRATOR`, `GENERAL_MANAGER`

## Known limits / business decisions pending
- Appendix A / Table 7 decisions `M7-D01`–`M7-D06` remain open with BEB Wine; defaults from the M7 workplan are applied (carrier references without fleet ownership, multiple consignments with strict reconciliation, reuse existing reservation policy, post at dispatch handover, partial pick allowed, configurable POD metadata/evidence reference).
- Substituted quantities are not implemented because no approval rule has been confirmed (`M7` 6.1 / Table 7 short picking).
- Only metadata and secure evidence references are stored; no file upload/retention backend or React UI is included in this backend-only repository.
- UAT findings, release notes and written business sign-off are not yet recorded; per M7 Definition of Done, a completed implementation/demo alone is not evidence of production readiness.
