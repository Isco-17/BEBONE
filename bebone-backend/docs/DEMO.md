# Milestone 3 Demo Script

Prerequisites: JDK 21, Docker, `./mvnw`, clean database. Run from `bebone-backend/`.

```bash
export BEBONE_JWT_SECRET="local-demo-secret-at-least-32-chars"
export POSTGRES_PORT=5432
docker compose up -d db
BEBONE_BOOTSTRAP_ADMIN_ENABLED=true \
BEBONE_BOOTSTRAP_ADMIN_USERNAME=admin \
BEBONE_BOOTSTRAP_ADMIN_PASSWORD='DemoAdmin123!' \
BEBONE_BOOTSTRAP_ADMIN_NAME='Demo Administrator' \
./mvnw spring-boot:run
```

1. Clean checkout proof: `GET http://localhost:8080/actuator/health` → `UP`; `GET /v3/api-docs` → `BEBONE API`.
2. Security: `GET /api/v1/products` without token → `401 UNAUTHENTICATED`; bad password → `401`; 4 login attempts within a minute → `429 TOO_MANY_REQUESTS`.
3. Login: `POST /api/v1/auth/login` `{ "username": "admin", "password": "DemoAdmin123!" }` → capture `accessToken`, `refreshToken`; `GET /api/v1/auth/me` → user + roles/permissions.
4. Master data: `POST /api/v1/locations`, `POST /api/v1/warehouses`, `POST /api/v1/categories`, `POST /api/v1/units-of-measure`.
5. Catalogue: `POST /api/v1/products` `{ "sku": "BEB-WINE-001", "name": "Demo Wine", "categoryId": 1, "baseUomId": 1 }`; `GET /api/v1/products?size=10&q=wine`; duplicate SKU → `409`; blank fields → `400 VALIDATION_FAILED`; `POST /api/v1/products/1/deactivate` and `/activate`; `DELETE /api/v1/products/1` → `405`.
6. RBAC & scope: create a `SALES_OFFICER` and a location-scoped `INVENTORY_OFFICER` via `POST /api/v1/users`; show `SALES_OFFICER` can read products but cannot read `/api/v1/audit-events` (`403`); show scoped officer can read own location/warehouse but gets `403` for another location; show `AUDITOR` can read audit events but cannot mutate master data (`403`).
7. Token lifecycle: `POST /api/v1/auth/refresh` with old refresh token → new pair; reusing old refresh token → `401`; `POST /api/v1/auth/logout` → old access token rejected (`401`).
8. Audit: `GET /api/v1/audit-events?entityType=PRODUCT` → `LOGIN_SUCCESS`, `PRODUCT_CREATED`, `PRODUCT_DEACTIVATED` with actor and correlation ID; `DELETE /api/v1/audit-events/1` → `404` (read-only).

Automated equivalent: `./mvnw -B verify` (18 tests, Testcontainers PostgreSQL 17).
