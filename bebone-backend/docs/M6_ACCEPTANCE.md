# Milestone 6 Acceptance & Test Report

Scope: `BEBONE_M6_Sales_Workplan.docx` (M6.1–M6.7) covering customer management, price lists/product pricing, sales order capture, approval workflow, stock-availability integration, reports and audit.

## Automated verification

Command (from `bebone-backend/`):
```bash
./mvnw -B verify
```
Expected: all tests pass against Testcontainers `postgres:17`, Flyway `V1`–`V11`, Hibernate `ddl-auto: validate`.

Targeted M6 verification run during implementation:
```bash
./mvnw -B -Dtest=SalesIntegrationTest test
```
Result: **BUILD SUCCESS** — 2 tests, 0 failures.

Regression smoke run:
```bash
./mvnw -B -Dtest=SalesIntegrationTest,ProcurementIntegrationTest,StockOperationsIntegrationTest,AuthenticationIntegrationTest test
```
Result: **BUILD SUCCESS** — 21 tests, 0 failures.

Demo verification (live backend against a clean PostgreSQL database with bootstrap admin):
```bash
BASE_URL=http://localhost:8080 ./docs/m6-demo.sh
```
Result: **M6 DEMO PASSED** — customer/pricing/order/approval/fulfilment/close, separation of duties, stock availability, reports and audit events verified.

| Area | Evidence |
| --- | --- |
| M6.2 Customer management | `customers` table (`V11`), `CustomerService/Controller`, unique code/tax identifier, status activate/deactivate, audit events |
| M6.3 Pricing | `price_lists` + `product_prices` (`V11`), overlap guard, effective-date quote endpoint, price snapshot on order line |
| M6.4 Sales order capture | `sales_orders` + `sales_order_lines`, server-side totals/discount/tax calculation (decimal), draft/update/list/detail APIs |
| M6.5 Approval workflow | submit/approve/reject/return/cancel/close/fulfill transitions, reason required for reject/return/cancel/close, self-approval blocked, approval history persisted |
| M6.6 Inventory integration | stock availability checked against M4 `stock_balances` before submit/approval; no direct balance edits from sales module |
| M6.7 Reporting/audit | `/api/v1/reports/sales/orders`, `/by-customer`, `/by-product`; audit events `SALES_ORDER_*` |

## API surface
- Customers: `POST/GET/PUT/PATCH status /api/v1/customers`
- Pricing: `/api/v1/price-lists`, `/api/v1/price-lists/{id}/items`, `/api/v1/prices/quote`
- Sales orders: `/api/v1/sales-orders` + `/submit|approve|reject|return|cancel|fulfill|close`
- Reports: `/api/v1/reports/sales/orders|by-customer|by-product`

## Known limits / business decisions
- Stock is availability-checked at submit/approval; reservation/issue posting remains a distribution/fulfilment concern (no silent balance mutation).
- One warehouse per order; line UOM must match product base UOM for M6 consistency with inventory ledger.
- Operating currency enforced by config (`bebone.sales.operating-currency`, default UGX); tax rate configurable (`bebone.sales.tax-rate-percent`).
- Credit control is data-only (`creditLimit`) with no automated blocking.
