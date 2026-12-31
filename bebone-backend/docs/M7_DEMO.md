# Milestone 7 Demo Scenario & Synthetic Dataset

Scope: `BEBONE_M7.docx` section 20 (end-to-end distribution demonstration) covering approved sales order fulfilment, short picking/packing, consignment dispatch with a single inventory issue, partial/successful delivery with POD reference, customer return restock and reconciling reports.

## Prerequisites
- Running PostgreSQL and backend (`./mvnw spring-boot:run`), with a bootstrap administrator (`admin` / `DemoAdmin123!` on a clean local database; override with `ADMIN_USER` / `ADMIN_PASS`).
- `curl` and `python3`.
- Run against a clean or non-production database: `./docs/m7-demo.sh` creates synthetic users, catalogue, sales order, consignment, delivery attempts and return case with a unique `M7XXXXXX` suffix.

```bash
BASE_URL=http://localhost:8080 ./docs/m7-demo.sh
```

## Demonstrated flow and expected outcomes
1. **Synthetic setup**: location, warehouse, base UOM, two products, and users for `SALES_OFFICER` (LOCATION scope + OPERATE), `SALES_MANAGER` (GLOBAL), `INVENTORY_OFFICER` (LOCATION scope + OPERATE), and `AUDITOR` (GLOBAL, read-only).
2. **Stock seed**: 100 units each of products A and B posted via `/api/v1/inventory/receipts` with `Idempotency-Key`; verified through `/api/v1/inventory/balances`.
3. **Approved sales order**: customer, price list and two prices (5000 UGX); draft order for 10 A + 10 B submitted and approved (separation of duties enforced by creator self-approval block).
4. **Fulfilment with shortage**: fulfilment task created/assigned/released; picking records 10 A picked and 7 B picked + 3 short; packing records 10 A and 7 B.
5. **Consignment and dispatch**: consignment created for 10 A + 7 B with carrier, vehicle and driver references (auto `READY_FOR_DISPATCH`); dispatch with `Idempotency-Key` plus identical retry → status `DISPATCHED`, exactly 2 `ISSUE` ledger movements, balances `90.0` A and `93.0` B.
6. **Delivery outcome & POD**: `PARTIAL` attempt delivers 10 A and 5 B with exception reason `Customer storage full` and POD evidence reference; `/proofs-of-delivery` returns scoped metadata; later `SUCCESSFUL` attempt delivers remaining 2 B → consignment `DELIVERED`.
7. **Customer return**: return case opened for 4 A, physically received (balance unchanged at `90.0`), inspected with `RESTOCK` disposition and 2 approved restockable units; `/post` by administrator with `Idempotency-Key` plus retry → balance `92.0` A; case closed.
8. **Reports & audit**: `/api/v1/reports/distribution/dispatches` (warehouse + date filter), `/exceptions`, `/returns`, and `/api/v1/audit-events?action=DISTRIBUTION_DISPATCHED` reconcile with ledger and distribution records.

Expected script output ends with:
`M7 DEMO PASSED: prefix=M7XXXXXX, order=<id>, consignment=CON-YYYYMMDD-XXXXXX, balanceA=92.0, balanceB=93.0.`

## Controls exercised
- Dispatch and return posting idempotency: repeated `Idempotency-Key` returns 200 without a second stock movement.
- Inventory integrity: dispatch `ISSUE` and accepted return `RETURN` are posted only through `StockLedgerService`; balances never directly edited.
- Scoped access: reports/POD/fulfilment/consignment reads follow role + warehouse permissions; `distribution:return_post` is restricted to `SYSTEM_ADMINISTRATOR` / `GENERAL_MANAGER`.
