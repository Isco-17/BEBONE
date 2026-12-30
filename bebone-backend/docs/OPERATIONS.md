# Operations: Backup, Restore, Known Limitations

## Backup
Use the PostgreSQL instance hosting `bebone` (container name `bebone-postgres` in `compose.yaml`).

```bash
docker exec bebone-postgres pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" --format=custom --file=/tmp/bebone.dump
docker cp bebone-postgres:/tmp/bebone.dump ./bebone-YYYYMMDD.dump
```

For production, schedule encrypted off-host copies of the dump and retain per-policy. Include the matching `BEBONE_JWT_SECRET` in the secrets backup/rotation runbook (secret itself must stay in a secrets manager, never in the dump).

The dump includes the append-only `stock_movements` ledger, `stock_balances` projection, `inventory_operations`, transfers/counts, warehouse access assignments and the `bebone_prevent_stock_movement_mutation` trigger.

## Restore
```bash
# Restore into a fresh, empty database of the same PostgreSQL major version
docker exec -i bebone-postgres pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB_RESTORE" --clean --if-exists --no-owner ./bebone-YYYYMMDD.dump
```
Then point `DB_URL` at the restored database and start the application. Flyway validates applied migrations (`ddl-auto: validate`); do not edit already-applied migration files. Verify `GET /actuator/health` → `UP`, spot-check `/api/v1/products`, `/api/v1/audit-events`, `/api/v1/inventory/movements`, and call `GET /api/v1/inventory/reconciliation` as a warehouse user (expect `discrepancyCount = 0`).

## Ledger consistency check
`stock_balances` is a materialised projection over `stock_movements` (`status = 'POSTED'` only). The application reconciles both on demand at `GET /api/v1/inventory/reconciliation`:

```sql
SELECT m.product_id, m.warehouse_id, SUM(m.quantity_delta) AS ledger_qty
FROM stock_movements m
WHERE m.status = 'POSTED'
GROUP BY m.product_id, m.warehouse_id
ORDER BY m.warehouse_id, m.product_id;
```

Compare against `stock_balances.quantity_on_hand`; any mismatch should be investigated via append-only correction/adjustment, never by editing movements (the DB trigger rejects UPDATE/DELETE on `stock_movements`).

## Known limitations (Milestone 4)
- Milestone 1–4 foundation only: procurement, sales, distribution, finance, invoicing, notifications and email/SMS are not implemented.
- No hard-delete API for business records; warehouses, storage locations, products, categories, UOMs and users are deactivated. `ProductService.assertActiveForNewTransaction(Long)` guards new transactional posting.
- No inventory valuation or costing (FIFO/weighted average); movements carry signed base-UOM quantities only, with no inter-UOM conversion factors.
- No multi-step approval workflow for stock counts or adjustments; authority is enforced by role permission (`inventory:adjust` for manager, `inventory:post` for officer) plus warehouse access level (VIEW/OPERATE). Separation of duties prevents administrators from posting stock directly.
- No negative-stock override: insufficient stock always returns `409 INSUFFICIENT_STOCK`; corrections require an approved adjustment or a reversal (which appends an opposite movement).
- `Idempotency-Key` deduplication is persisted in `inventory_operations` for stock operations; key values are scoped to the operation type and request fingerprint.
- Warehouse scope is enforced in application services and `PermissionGuard`, not PostgreSQL row-level security; global-scope users bypass warehouse narrowing but still require inventory permissions.
- Bootstrap admin is env-gated and disabled by default; no production admin provisioning UI or CLI beyond first empty database.
- Stateless JWT cannot be revoked by user action without token version increment or refresh-token revocation; changing `BEBONE_JWT_SECRET` invalidates all tokens.
- Login rate limiter is in-memory per instance (`BEBONE_LOGIN_RATE_LIMIT`, default 3); use a shared store before horizontal scaling.
- Audit events are append-only with actor, correlation ID, action, entity ID and JSONB summary; no tamper-evident hash chain or archival pipeline yet.
- No object storage, attachments, or multi-tenant separation.
