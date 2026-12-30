# Milestone 6 Demo Scenario & Synthetic Dataset

Scope: `BEBONE_M6_Sales_Workplan.docx` (customer management, price lists and product prices, sales order capture, approval workflow, stock-availability integration, sales reports and audit).

## Prerequisites
- Running PostgreSQL (`docker compose up -d db`) and backend (`./mvnw spring-boot:run`), with a bootstrap administrator (`admin` / `DemoAdmin123!` on a clean local database; override with `ADMIN_USER` / `ADMIN_PASS`).
- `curl` and `python3`.
- Run against a clean or non-production database: `./docs/m6-demo.sh` creates synthetic users, catalogue, customer, price list and sales orders with a unique `M6XXXXXX` suffix.

```bash
BASE_URL=http://localhost:8080 ./docs/m6-demo.sh
```

## Demonstrated flow and expected outcomes
1. **Synthetic setup**: location, warehouse, base UOM, product, and users for `SALES_OFFICER` (LOCATION scope + OPERATE warehouse access), `SALES_MANAGER` (GLOBAL), and `INVENTORY_OFFICER` (LOCATION scope + OPERATE warehouse access).
2. **Stock seed**: 100 units posted via `/api/v1/inventory/receipts` with an `Idempotency-Key`; balance verified through `/api/v1/inventory/balances`.
3. **Customer master data**: customer with unique `customerCode` and case-insensitive unique `taxIdentifier` → duplicate code returns `409`; status deactivate/reactivate via `PATCH /{id}/status`.
4. **Pricing**: active price list in operating currency `UGX`, product price with effective date, overlapping active price window returns `409`; `GET /api/v1/prices/quote` returns `5000`.
5. **Sales order capture**: officer creates draft order for 10 units at `5000` → server-side `grandTotal=50000` (tax `0`), price-list price enforced, submits for approval.
6. **Separation of duties & stock availability**: creator self-approval returns `403`; second order for 999 units returns `409` on submit (insufficient stock) and is cancelled with reason; approval history records `SUBMITTED`, `APPROVED`, `FULFILLED`, `CLOSED`.
7. **Approval, fulfilment and close**: manager approves, store officer marks fulfilled (`sales:fulfill` + OPERATE warehouse access), manager closes with reason; no direct stock-balance mutation by the sales module.
8. **Reports & audit**: `/api/v1/reports/sales/orders`, `/by-customer`, `/by-product`, and `/api/v1/audit-events?action=SALES_ORDER_APPROVED`.

Expected script output ends with:
`M6 DEMO PASSED: prefix=M6XXXXXX, order=<id>, grandTotal=50000, stock balance unchanged=100.0.`

## Configuration exercised
`bebone.sales` in `src/main/java/com/bebone/sales/common/SalesProperties.java` (operating currency `UGX`, tax rate `0`, approval threshold `100000000`, negative stock disallowed). All properties can be overridden via `BEBONE_SALES_*` environment variables; setting `allow-negative-stock=true` disables the stock-availability check.
