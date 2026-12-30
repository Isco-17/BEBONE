# Milestone 5 Acceptance & Test Report

Scope: `BEBONE_M5_Full_Workplan.docx` (work packages `M5.1`–`M5.7`, Section 4 business rules requiring confirmation, Section 16 acceptance criteria, Appendix A demonstration scenario). All proposed/unverified controls were implemented under the stakeholder decision that they are verified and validated. This document records implementation evidence, not external stakeholder sign-off.

## Automated verification

Command (from `bebone-backend/`):
```bash
./mvnw -B verify
```
Result: **BUILD SUCCESS** — 56 tests run, 0 failures, 0 errors, 0 skipped (Testcontainers `postgres:17`, Flyway `V1`–`V9`, Hibernate `ddl-auto: validate`). Surefire reports: `target/surefire-reports/`.

| Test class | Tests | Coverage |
| --- | ---: | --- |
| `com.bebone.procurement.ProcurementRulesTest` | 5 | Decimal tax/subtotal arithmetic, PO line status and reversal, PO lifecycle/amendment count, UOM conversion and dimension check, configuration defaults |
| `com.bebone.ProcurementIntegrationTest` | 5 | Requisition → PO → partial GRN → accepted-only inventory posting, reports, audit, over-delivery and unauthorised actions |
| `com.bebone.ProcurementWorkflowIntegrationTest` | 8 | Supplier identity/links, direct purchase/currency/high-value/reject, strict no self-approval (admin included), PO amendment/reapproval/history, reduce-below-received and close, over-delivery override/reversal/immutability, UOM conversion/warehouse scope, Flyway/decimal/CHECK constraints |
| `com.bebone.ProcurementConcurrencyIntegrationTest` | 2 | Concurrent GRN posts cannot over-receive against the same PO line; concurrent duplicate `Idempotency-Key` posts once |
| `com.bebone.inventory.QuantityRulesTest` | 2 | M4 quantity rule regression |
| `com.bebone.StockOperationsIntegrationTest` | 8 | M4 stock operations regression |
| `com.bebone.InventoryAuthorizationIntegrationTest` | 3 | M4 RBAC/warehouse scope regression |
| `com.bebone.InventoryConcurrencyIntegrationTest` | 2 | M4 concurrency regression |
| `com.bebone.WarehouseMasterDataIntegrationTest` | 3 | M4 warehouse master data regression |
| `com.bebone.AuthenticationIntegrationTest` | 6 | M3 auth regression |
| `com.bebone.AuthorizationIntegrationTest` | 3 | M3 RBAC/location-scope regression |
| `com.bebone.CatalogueAndAuditIntegrationTest` | 2 | M3 catalogue/audit regression |
| `com.bebone.security.PasswordPolicyTest` | 4 | M3 password policy regression |
| `com.bebone.catalog.ProductRequestTest` | 3 | M3 product validation regression |

## Acceptance checklist

| Ref | Requirement / workplan item | Evidence |
| --- | --- | --- |
| M5.1 | Supplier management: unique code + business/tax identifier, search, status, supplier-product links, audit | `V7`, `V9`, `Supplier`, `SupplierProduct`, `SupplierService`, `SupplierController`, `ProcurementWorkflowIntegrationTest.supplierBusinessIdentifierAndProductLinksAreEnforced` |
| M5.2 | Purchase requisitions: draft/submit/approve/reject/return, strict self-approval prevention, stage-tagged approval history | `PurchaseRequisitionService`, `ProcurementApprovalEvent`, `/api/v1/procurement/approval-events`, `ProcurementWorkflowIntegrationTest.adminCannotSelfApproveRequisitionsOrPurchaseOrders` |
| M5.3 | Purchase orders: unique numbering, server-side currency/tax totals, line statuses, approve/reject/issue/amend/reapprove/close/cancel, direct-purchase authority, high-value threshold | `PurchaseOrderService`, `PurchaseOrderController`, `V9`, `ProcurementProperties`, `ProcurementWorkflowIntegrationTest.directPurchaseHighValueCurrencyAndRejectControlsAreEnforced`, `poAmendmentRequiresReasonAndReapprovalAndRecordsHistory`, `amendmentCannotReduceBelowReceivedAndCloseBlocksFurtherReceiving` |
| M5.4 | Goods receiving: draft/submit/post/reject/reverse, delivered/accepted/rejected separation, rejection reasons, supplier delivery/invoice references, warehouse OPERATE scope | `GoodsReceiptService`, `GoodsReceiptController`, `GoodsReceiptDtos`, `ProcurementWorkflowIntegrationTest.overDeliveryOverrideReversalAndPostedGrnImmutabilityAreEnforced` |
| M5.5 | Inventory integration: M4 ledger posting, atomic transaction, `Idempotency-Key`, over-receipt/over-delivery override, UOM-to-base conversion, authorised compensating reversal | `GoodsReceiptService.post`/`reverse`, `ProcurementQuantityService`, `StockLedgerService`, `PurchaseOrderRepository.findByIdForUpdate`, `V9` immutability triggers, `ProcurementConcurrencyIntegrationTest`, `ProcurementWorkflowIntegrationTest.uomConversionAndWarehouseScopeAreEnforced` |
| M5.6 | Reports and audit: open/overdue POs, supplier history (ordered + received value), warehouse-scoped receipt summaries, outstanding quantities, approval events, audit trail | `ProcurementReportService`, `ProcurementReportController`, `ProcurementApprovalController`, `AuditService`, `ProcurementWorkflowIntegrationTest.poAmendmentRequiresReasonAndReapprovalAndRecordsHistory` |
| M5.7 | Testing, API docs, demo scenario, operations and acceptance pack | `ProcurementRulesTest`, `ProcurementWorkflowIntegrationTest`, `ProcurementConcurrencyIntegrationTest`, `/swagger-ui.html`, `docs/M5_DEMO.md`, `docs/m5-demo.sh`, `docs/OPERATIONS.md`, `docs/M5_ACCEPTANCE.md`, `README.md` |

### Section 4 business rules (validated controls)
| Rule | Implementation |
| --- | --- |
| Supplier identity: unique code + unique business/tax identifier | Case-insensitive unique indexes on `suppliers.supplier_code` and `LOWER(business_identifier)`; `SupplierService.validateBusinessIdentifier` |
| Requisition approval before PO conversion; authorised direct purchase only | `PurchaseRequisitionService.requireApproved`, `procurement:direct_purchase` + `bebone.procurement.allow-direct-purchase` |
| PO approval before issue; configurable high-value threshold | `PurchaseOrderService.ensureApprovalAuthority`, `bebone.procurement.high-value-threshold`, `procurement:approve_high_value` |
| Partial delivery and over-delivery override | Outstanding quantity checks in `GoodsReceiptService`; over-delivery requires `procurement:override` + `overrideReason` and `bebone.procurement.allow-over-delivery-override`; accepted quantity can never exceed outstanding |
| Damaged/rejected quantities recorded separately | `deliveredQuantity`, `acceptedQuantity`, `rejectedQuantity`, `rejectionReason`; only accepted base quantity hits the ledger |
| Price/quantity amendments with reason and reapproval | `POST /api/v1/purchase-orders/{id}/amend`; post-approval amendments reset to `PENDING_APPROVAL`; cannot reduce below received or remove received lines; approval events + audit |
| Cancellation and administrative close state rules | `cancel` blocks receipts and received quantities; `close` requires reason, cancels remaining lines, blocks further receiving |
| Currency, tax, no invoice/payment workflow | Single `bebone.procurement.operating-currency` and `tax-rate-percent` applied server-side; `supplierInvoiceReference` recorded for traceability only |
| GRN immutability and reversal | `trg_goods_receipts_posted_immutable`, `trg_goods_receipt_lines_posted_immutable`; `POST /api/v1/goods-receipts/{id}/reverse` appends opposite `REVERSAL` movement and restores PO outstanding quantity |
| Idempotency, no direct workflow status edits, base UOM conversion, NUMERIC precision | `IdempotencyService` on GRN posting; status transitions only via service endpoints; `ProcurementQuantityService` uses `units_of_measure.conversion_factor_to_base` + dimension; `NUMERIC(18,4)` quantities and `NUMERIC(19,4)` amounts |

## Manual demonstration checklist
Run `./docs/m5-demo.sh` against a clean local instance (see `docs/M5_DEMO.md`). Expected: `M5 DEMO PASSED`, `Received value: 22000.0`, `final balance=22.0`, approval events include `AMENDMENT_PENDING_APPROVAL`, `AMENDED`, `REJECTED`, `CLOSED`, and GRN audit events include `GOODS_RECEIPT_REVERSED`.

Additional checks:
- Repeat GRN post with the same `Idempotency-Key` → `409 CONFLICT`, stock unchanged.
- Directly `UPDATE` or `DELETE` a posted GRN/line in PostgreSQL → rejected by trigger.
- Reverse a posted GRN twice → first `200`, second `409`.
- Set `BEBONE_PROCUREMENT_ALLOW_GRN_REVERSAL=false` (or `ALLOW_OVER_DELIVERY_OVERRIDE=false`, `ALLOW_DIRECT_PURCHASE=false`) → corresponding action returns `403`.

## Deferred / known issues
See `docs/OPERATIONS.md` ("Known limitations (Milestones 4 & 5)"). No blocking M5 defects remain; supplier invoicing/payments, credit notes, multi-currency/multi-tax, delegated approval matrices and notifications are outside the verified M5 scope.

## Sign-off
- [ ] Development verification complete (`./mvnw -B verify`, 56/56 passing)
- [ ] Demo scenario witnessed (`docs/m5-demo.sh`)
- [ ] Stakeholder acceptance / Milestone 5 sign-off pending
