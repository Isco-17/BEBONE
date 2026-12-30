# Operations: Backup, Restore, Known Limitations

## Backup
Use the PostgreSQL instance hosting `bebone` (container name `bebone-postgres` in `compose.yaml`).

```bash
docker exec bebone-postgres pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" --format=custom --file=/tmp/bebone.dump
docker cp bebone-postgres:/tmp/bebone.dump ./bebone-YYYYMMDD.dump
```

For production, schedule encrypted off-host copies of the dump and retain per-policy. Include the matching `BEBONE_JWT_SECRET` in the secrets backup/rotation runbook (secret itself must stay in a secrets manager, never in the dump).

The dump includes the append-only `stock_movements` ledger, `stock_balances` projection, `inventory_operations`, `inventory_lots`, `inventory_approval_events`, `product_uom_conversions`, transfers/counts, warehouse access assignments, the `bebone_prevent_stock_movement_mutation` trigger, procurement master data (`suppliers`, `supplier_products`), requisitions, purchase orders, goods receipts, `procurement_approval_events`, and the `bebone_prevent_posted_grn_mutation` / `bebone_prevent_posted_grn_line_mutation` triggers.

## Restore
```bash
# Restore into a fresh, empty database of the same PostgreSQL major version
docker exec -i bebone-postgres pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB_RESTORE" --clean --if-exists --no-owner ./bebone-YYYYMMDD.dump
```
Then point `DB_URL` at the restored database and start the application. Flyway validates applied migrations (`V1`–`V10`, `ddl-auto: validate`); do not edit already-applied migration files. Verify `GET /actuator/health` → `UP`, spot-check `/api/v1/products`, `/api/v1/suppliers`, `/api/v1/purchase-orders`, `/api/v1/goods-receipts`, `/api/v1/procurement/approval-events`, `/api/v1/inventory/lots`, `/api/v1/inventory/approval-events`, `/api/v1/audit-events`, `/api/v1/inventory/movements`, and call `GET /api/v1/inventory/reconciliation` as a warehouse user (expect `discrepancyCount = 0`).

## Ledger consistency check
`stock_balances` is a materialised projection over `stock_movements` (`status = 'POSTED'` only). The application reconciles both on demand at `GET /api/v1/inventory/reconciliation`:

```sql
SELECT m.product_id, m.warehouse_id, m.lot_id, SUM(m.quantity_delta) AS ledger_qty
FROM stock_movements m
WHERE m.status = 'POSTED'
GROUP BY m.product_id, m.warehouse_id, m.lot_id
ORDER BY m.warehouse_id, m.product_id, m.lot_id NULLS FIRST;
```

Compare against `stock_balances.quantity_on_hand`; any mismatch should be investigated via append-only correction/adjustment, never by editing movements (the DB trigger rejects UPDATE/DELETE on `stock_movements`).

## Known limitations (Milestones 4 & 5)
- Milestones 1–5 foundation only: sales/distribution, supplier invoicing, payments, credit notes, notifications and email/SMS are not implemented. Supplier/PO invoice references are recorded for traceability, not for accounts payable.
- Single configured operating currency (`bebone.procurement.operating-currency`, default `UGX`) and a single system-wide tax rate (`bebone.procurement.tax-rate-percent`); POs in other currencies or with differing supplier tax rates are rejected.
- High-value approval uses a single system-wide threshold (`bebone.procurement.high-value-threshold`) and one elevated permission (`procurement:approve_high_value`) rather than per-user/per-category delegated limits.
- No hard-delete API for business records; warehouses, storage locations, products, categories, UOMs and users are deactivated. `ProductService.assertActiveForNewTransaction(Long)` guards new transactional posting.
- No inventory valuation or costing (FIFO/weighted average); movements carry signed base-UOM quantities. Inter-UOM conversion uses product-specific `product_uom_conversions` when configured, otherwise `units_of_measure.conversion_factor_to_base` with matching dimension; mixed-dimension conversion is rejected.
- Stock transfers and stock counts support draft → submit → approve/reject/cancel with recorded `inventory_approval_events` and separation of duties (officer cannot approve own request). Direct stock adjustments and reversals remain single-step authorised actions (`inventory:adjust`); warehouse access level (VIEW/OPERATE) is still enforced. Separation of duties prevents administrators from posting stock directly.
- Batch/lot tracking uses FEFO expiry-first allocation for issues and transfers, lot quarantine/release, and lot-aware balances, reports and reconciliation; expiry dates are optional for `LOT`-tracked products and required for `EXPIRY`-tracked products.
- No negative-stock override: insufficient stock always returns `409 INSUFFICIENT_STOCK`; corrections require an approved adjustment or a reversal (which appends an opposite movement).
- Posted GRNs are immutable at the database level; corrections require a reversal by an actor with `procurement:override` and warehouse OPERATE access. Reversals are only permitted while `bebone.procurement.allow-posted-grn-reversal` is `true`.
- `Idempotency-Key` deduplication is persisted in `inventory_operations` for stock operations and GRN posting; key values are scoped to the operation type and request fingerprint.
- Warehouse scope is enforced in application services and `PermissionGuard`, not PostgreSQL row-level security; global-scope users bypass warehouse narrowing but still require inventory/procurement permissions.
- Bootstrap admin is env-gated and disabled by default; no production admin provisioning UI or CLI beyond first empty database.
- Stateless JWT cannot be revoked by user action without token version increment or refresh-token revocation; changing `BEBONE_JWT_SECRET` invalidates all tokens.
- Login rate limiter is in-memory per instance (`BEBONE_LOGIN_RATE_LIMIT`, default 3); use a shared store before horizontal scaling.
- Audit events are append-only with actor, correlation ID, action, entity ID and JSONB summary; no tamper-evident hash chain or archival pipeline yet.
- No object storage, attachments, or multi-tenant separation.
