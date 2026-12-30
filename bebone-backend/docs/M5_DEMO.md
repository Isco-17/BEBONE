# Milestone 5 Demo Scenario & Synthetic Dataset

Scope: `BEBONE_M5_Full_Workplan.docx` (supplier master data, requisitions, approvals, purchase orders, goods receiving, inventory integration, reporting, audit and access controls), including the proposed/unverified controls now treated as stakeholder-validated.

## Prerequisites
- Running PostgreSQL (`docker compose up -d db`) and backend (`./mvnw spring-boot:run`), with a bootstrap administrator (`admin` / `DemoAdmin123!` on a clean local database; override with `ADMIN_USER` / `ADMIN_PASS`).
- `curl` and `python3`.
- Run against a clean or non-production database: `./docs/m5-demo.sh` creates synthetic users, catalogue, suppliers and procurement documents with a unique `M5XXXXXX` suffix.

```bash
BASE_URL=http://localhost:8080 ./docs/m5-demo.sh
```

## Demonstrated flow and expected outcomes
1. **Synthetic setup**: location, warehouse, base UOM (default factor 1), carton UOM (`conversionFactorToBase=12`, dimension `count`), product, and users for `PROCUREMENT_OFFICER`, `PROCUREMENT_MANAGER`, `GENERAL_MANAGER`, `INVENTORY_OFFICER` (LOCATION scope + OPERATE warehouse access), and `AUDITOR`.
2. **Supplier identity & links**: supplier with case-insensitive unique `businessIdentifier` (business/tax ID) → duplicate returns `409`; supplier-product link with code/lead time/preferred flag → duplicate returns `409`.
3. **Requisition → approval → PO**: officer creates and submits requisition; self-approval returns `403`; manager approves; officer creates PO from approved requisition (server-side `UGX` currency and configured tax rate), submits; self-approval returns `403`; manager approves; officer issues.
4. **Partial receiving & idempotency**: store officer creates GRN for 24 ordered, 22 accepted, 2 rejected with reason; `POST /{id}/post` with `Idempotency-Key: demo-m5-post-...` posts only 22 accepted units into stock; repeating the same key returns `409` and balance stays `22`.
5. **Controlled PO amendment**: officer amends issued PO (10 → 30) with reason; PO returns to `PENDING_APPROVAL`, issuing/receiving is blocked, `amendmentCount=1`; manager reapproves; officer reissues. Approval history shows `AMENDMENT_PENDING_APPROVAL` and `AMENDED`.
6. **Over-delivery override & posting controls**: store officer's self-override returns `403`; unapproved over-delivery returns `409`; administrator records an authorised override with reason, delivered 10 / accepted 8 / rejected 2; posting moves stock to `30` and PO becomes `FULLY_RECEIVED`.
7. **Posted GRN immutability & reversal**: `UPDATE` / `DELETE` on posted `goods_receipts` / `goods_receipt_lines` is rejected by DB triggers; authorised `POST /api/v1/goods-receipts/{id}/reverse` with reason appends a negative `REVERSAL` stock movement, restores PO outstanding quantity, sets GRN `REVERSED`, and a second reversal returns `409`. Final balance: `22`.
8. **Administrative close**: officer closes PO with reason (`CLOSED`, outstanding lines `CANCELLED`); further GRN creation returns `409`.
9. **Direct purchase & high-value threshold**: officer creates direct PO (no requisition) for `150,000,000 UGX`; manager approval returns `403` and reject returns PO to `DRAFT`; general manager approves after resubmission; officer issues. A carton (12 base units) against a 1-unit PO returns `409` (UOM dimension/conversion guard).
10. **Reports & history**: open orders, supplier history with `totalReceivedValue` (`22000`), warehouse-scoped receipts, `GET /api/v1/procurement/approval-events`, and `GET /api/v1/audit-events` with `GOODS_RECEIPT_REVERSED` and `PURCHASE_ORDER_AMENDED`.

Expected script output ends with:
`M5 DEMO PASSED: prefix=M5XXXXXX, final balance=22.0, GRN immutability/reversal and all controls verified.`

## Configuration exercised
`bebone.procurement` in `src/main/resources/application.yml` (operating currency `UGX`, tax `0`, high-value threshold `100000000`, direct purchase / over-delivery override / posted GRN reversal enabled). All flags can be overridden by `BEBONE_PROCUREMENT_*` environment variables; setting any control to `false` disables that behaviour with `403`.
