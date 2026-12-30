# Operations: Backup, Restore, Known Limitations

## Backup
Use the PostgreSQL instance hosting `bebone` (container name `bebone-postgres` in `compose.yaml`).

```bash
docker exec bebone-postgres pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" --format=custom --file=/tmp/bebone.dump
docker cp bebone-postgres:/tmp/bebone.dump ./bebone-YYYYMMDD.dump
```

For production, schedule encrypted off-host copies of the dump and retain per-policy. Include the matching `BEBONE_JWT_SECRET` in the secrets backup/rotation runbook (secret itself must stay in a secrets manager, never in the dump).

## Restore
```bash
# Restore into a fresh, empty database of the same PostgreSQL major version
docker exec -i bebone-postgres pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB_RESTORE" --clean --if-exists --no-owner ./bebone-YYYYMMDD.dump
```
Then point `DB_URL` at the restored database and start the application. Flyway validates applied migrations (`ddl-auto: validate`); do not edit already-applied migration files. Verify `GET /actuator/health` → `UP` and spot-check `/api/v1/products` and `/api/v1/audit-events`.

## Known limitations (Milestone 3)
- Milestone 1–3 foundation only: inventory stock ledger (`stock_movements` table reserved), procurement, sales, distribution, finance, reporting, notifications are not implemented.
- No hard-delete API for business records; products/categories/UOMs/users/locations are deactivated. `ProductService.assertActiveForNewTransaction(Long)` is the guard for future transactional modules (MST-004).
- Bootstrap admin is env-gated and disabled by default; no production admin provisioning UI or CLI beyond first empty database.
- Stateless JWT cannot be revoked by user action without token version increment or refresh-token revocation; changing `BEBONE_JWT_SECRET` invalidates all tokens.
- Login rate limiter is in-memory per instance (`BEBONE_LOGIN_RATE_LIMIT`, default 10); use a shared store before horizontal scaling.
- Audit events are append-only with actor, correlation ID, action, entity ID and JSONB summary; no tamper-evident hash chain or archival pipeline yet.
- No database-level row security; location scoping is enforced in application services and `PermissionGuard`.
- No object storage, email/SMS notifications, or multi-tenant separation.
