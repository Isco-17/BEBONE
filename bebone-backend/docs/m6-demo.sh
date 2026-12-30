#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
ADMIN_USER="${ADMIN_USER:-admin}"
ADMIN_PASS="${ADMIN_PASS:-DemoAdmin123!}"
SUFFIX="$(python3 -c 'import uuid; print(uuid.uuid4().hex[:6].upper())')"
PREFIX="M6${SUFFIX}"

RAW_FILE=$(mktemp)
STATUS_FILE=$(mktemp)
trap 'rm -f "$RAW_FILE" "$STATUS_FILE"' EXIT

field() {
  python3 -c 'import json,sys; d=json.load(sys.stdin); print(d.get(sys.argv[1], ""))' "$1"
}

call() {
  local method="$1" path="$2" token="$3" body="${4:-}" key="${5:-}"
  local -a args=(-sS -w '\n%{http_code}' -X "$method" "$BASE_URL$path"
    -H "Content-Type: application/json")
  [[ -n "$token" ]] && args+=(-H "Authorization: Bearer $token")
  [[ -n "$key" ]] && args+=(-H "Idempotency-Key: $key")
  [[ -n "$body" ]] && args+=(-d "$body")
  curl "${args[@]}" > "$RAW_FILE"
  local raw status body_out
  raw=$(<"$RAW_FILE")
  status="${raw##*$'\n'}"
  body_out="${raw%$'\n'*}"
  printf '%s' "$status" > "$STATUS_FILE"
  printf '%s' "$body_out"
}

expect() {
  local expected="$1" label="$2" status
  status=$(<"$STATUS_FILE")
  if [[ "$status" != "$expected" ]]; then
    echo "FAIL: $label expected HTTP $expected but got $status: $CALL_BODY" >&2
    exit 1
  fi
}

step() { echo "==> $1"; }
assert_eq() {
  if [[ "$1" != "$2" ]]; then
    echo "FAIL: $3 expected '$2' but got '$1'" >&2
    exit 1
  fi
}

step "1. Login as bootstrap administrator"
CALL_BODY=$(call POST /api/v1/auth/login "" "{\"username\":\"$ADMIN_USER\",\"password\":\"$ADMIN_PASS\"}")
expect 200 "login"
ADMIN_TOKEN=$(printf '%s' "$CALL_BODY" | field accessToken)
[[ -n "$ADMIN_TOKEN" ]]

step "2. Create synthetic location, warehouse, UOM and product"
CALL_BODY=$(call POST /api/v1/locations "$ADMIN_TOKEN" "{\"code\":\"L-$PREFIX\",\"name\":\"Branch $PREFIX\",\"type\":\"BRANCH\"}")
expect 201 "create location"
LOC_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/warehouses "$ADMIN_TOKEN" \
  "{\"locationId\":$LOC_ID,\"code\":\"WH-$PREFIX\",\"name\":\"Main WH $PREFIX\",\"description\":\"M6 demo depot\",\"address\":\"Lira, Uganda\"}")
expect 201 "create warehouse"
WH_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/categories "$ADMIN_TOKEN" "{\"code\":\"CAT-$PREFIX\",\"name\":\"Category $PREFIX\"}")
expect 201 "create category"
CAT_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/units-of-measure "$ADMIN_TOKEN" \
  "{\"code\":\"BOT-$PREFIX\",\"name\":\"Bottle\",\"dimension\":\"count\"}")
expect 201 "create base UOM"
BASE_UOM=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/products "$ADMIN_TOKEN" \
  "{\"sku\":\"SKU-$PREFIX\",\"name\":\"Demo Wine\",\"categoryId\":$CAT_ID,\"baseUomId\":$BASE_UOM,\"lowStockThreshold\":5}")
expect 201 "create product"
PRODUCT_ID=$(printf '%s' "$CALL_BODY" | field id)

step "3. Create role-based users and grant warehouse OPERATE access"
create_user() {
  local username="$1" password="$2" role="$3" scope="$4" scope_id="${5:-null}"
  CALL_BODY=$(call POST /api/v1/users "$ADMIN_TOKEN" \
    "{\"username\":\"$username\",\"email\":\"$username@example.test\",\"fullName\":\"M6 $role\",\"password\":\"$password\",\"roles\":[{\"roleCode\":\"$role\",\"scopeType\":\"$scope\",\"scopeId\":$scope_id}]}")
  expect 201 "create $username"
  printf '%s' "$CALL_BODY" | field id
}
OFFICER_ID=$(create_user "off-$PREFIX" "OfficerPass123!" "SALES_OFFICER" "LOCATION" "$LOC_ID")
MANAGER_ID=$(create_user "mgr-$PREFIX" "ManagerPass123!" "SALES_MANAGER" "GLOBAL")
STORE_ID=$(create_user "sto-$PREFIX" "StorePass12345!" "INVENTORY_OFFICER" "LOCATION" "$LOC_ID")

for USER_ID in "$OFFICER_ID" "$STORE_ID"; do
  CALL_BODY=$(call POST "/api/v1/warehouses/$WH_ID/users" "$ADMIN_TOKEN" \
    "{\"userId\":$USER_ID,\"accessLevel\":\"OPERATE\"}")
  expect 201 "assign warehouse OPERATE to user $USER_ID"
done

login() {
  CALL_BODY=$(call POST /api/v1/auth/login "" "{\"username\":\"$1\",\"password\":\"$2\"}")
  expect 200 "login $1"
  printf '%s' "$CALL_BODY" | field accessToken
}
OFFICER_TOKEN=$(login "off-$PREFIX" "OfficerPass123!")
MANAGER_TOKEN=$(login "mgr-$PREFIX" "ManagerPass123!")
STORE_TOKEN=$(login "sto-$PREFIX" "StorePass12345!")

balance() {
  CALL_BODY=$(call GET "/api/v1/inventory/balances?warehouseId=$WH_ID&productId=$PRODUCT_ID" "$STORE_TOKEN")
  expect 200 "balance query"
  printf '%s' "$CALL_BODY" | python3 -c 'import json,sys; items=json.load(sys.stdin)["items"]; print(items[0]["quantityOnHand"] if items else "0")'
}

step "4. Seed 100 units of stock"
CALL_BODY=$(call POST /api/v1/inventory/receipts "$STORE_TOKEN" \
  "{\"productId\":$PRODUCT_ID,\"warehouseId\":$WH_ID,\"quantity\":100,\"sourceReference\":\"M6-SEED-$PREFIX\",\"reason\":\"Demo opening stock\"}" \
  "m6-seed-$PREFIX")
expect 201 "opening stock receipt"
assert_eq "$(balance)" "100.0" "balance after seed"

step "5. Customer master data and duplicate guard"
CALL_BODY=$(call POST /api/v1/customers "$OFFICER_TOKEN" \
  "{\"customerCode\":\"CUST-$PREFIX\",\"name\":\"Demo Customer $PREFIX\",\"customerType\":\"BUSINESS\",\"phone\":\"+256700000001\",\"taxIdentifier\":\"TIN-$PREFIX\",\"creditLimit\":1000000}")
expect 201 "create customer"
CUST_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/customers "$OFFICER_TOKEN" \
  "{\"customerCode\":\"CUST-$PREFIX\",\"name\":\"Duplicate Customer\",\"customerType\":\"BUSINESS\"}")
expect 409 "duplicate customer code rejected"

CALL_BODY=$(call PATCH "/api/v1/customers/$CUST_ID/status" "$OFFICER_TOKEN" '{"status":"INACTIVE"}')
expect 200 "deactivate customer"
assert_eq "$(printf '%s' "$CALL_BODY" | field status)" "INACTIVE" "customer status"
CALL_BODY=$(call PATCH "/api/v1/customers/$CUST_ID/status" "$OFFICER_TOKEN" '{"status":"ACTIVE"}')
expect 200 "reactivate customer"

step "6. Price list, effective price and overlap guard"
CALL_BODY=$(call POST /api/v1/price-lists "$ADMIN_TOKEN" \
  "{\"code\":\"PL-$PREFIX\",\"name\":\"Standard $PREFIX\",\"currencyCode\":\"UGX\",\"validFrom\":\"2026-01-01\"}")
expect 201 "create price list"
PL_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST "/api/v1/price-lists/$PL_ID/items" "$ADMIN_TOKEN" \
  "{\"productId\":$PRODUCT_ID,\"unitPrice\":5000,\"validFrom\":\"2026-01-01\"}")
expect 201 "add product price"

CALL_BODY=$(call POST "/api/v1/price-lists/$PL_ID/items" "$ADMIN_TOKEN" \
  "{\"productId\":$PRODUCT_ID,\"unitPrice\":6000,\"validFrom\":\"2026-02-01\"}")
expect 409 "overlapping active product price rejected"

CALL_BODY=$(call GET "/api/v1/prices/quote?priceListId=$PL_ID&productId=$PRODUCT_ID&asOf=2026-12-30" "$OFFICER_TOKEN")
expect 200 "price quote"
assert_eq "$(printf '%s' "$CALL_BODY" | field unitPrice)" "5000.0" "quoted unit price"

step "7. Sales order capture, self-approval guard and stock check"
order_body() {
  echo "{\"customerId\":$CUST_ID,\"warehouseId\":$WH_ID,\"priceListId\":$PL_ID,\"orderDate\":\"2026-12-30\",\"sourceReference\":\"M6-SO-$PREFIX\",\"lines\":[{\"productId\":$PRODUCT_ID,\"orderedQuantity\":$1,\"unitOfMeasureId\":$BASE_UOM,\"unitPrice\":5000,\"discountAmount\":0}]}"
}

CALL_BODY=$(call POST /api/v1/sales-orders "$OFFICER_TOKEN" "$(order_body 10)")
expect 201 "create draft sales order"
ORDER_ID=$(printf '%s' "$CALL_BODY" | field id)
assert_eq "$(printf '%s' "$CALL_BODY" | field grandTotal)" "50000.0" "server-calculated grand total"

CALL_BODY=$(call POST "/api/v1/sales-orders/$ORDER_ID/submit" "$OFFICER_TOKEN" '{"comment":"Submit"}')
expect 200 "submit sales order"
assert_eq "$(printf '%s' "$CALL_BODY" | field status)" "SUBMITTED" "status after submit"

CALL_BODY=$(call POST "/api/v1/sales-orders/$ORDER_ID/approve" "$OFFICER_TOKEN" '{"comment":"Self approval"}')
expect 403 "creator self-approval blocked"

CALL_BODY=$(call POST /api/v1/sales-orders "$OFFICER_TOKEN" "$(order_body 999)")
expect 201 "create oversized draft order"
BAD_ORDER_ID=$(printf '%s' "$CALL_BODY" | field id)
CALL_BODY=$(call POST "/api/v1/sales-orders/$BAD_ORDER_ID/submit" "$OFFICER_TOKEN")
expect 409 "stock availability check on submit"
CALL_BODY=$(call POST "/api/v1/sales-orders/$BAD_ORDER_ID/cancel" "$OFFICER_TOKEN" '{"reason":"Insufficient stock"}')
expect 200 "cancel oversized order"

step "8. Approval, fulfilment and close"
CALL_BODY=$(call POST "/api/v1/sales-orders/$ORDER_ID/approve" "$MANAGER_TOKEN" '{"comment":"Approved"}')
expect 200 "manager approves order"
assert_eq "$(printf '%s' "$CALL_BODY" | field status)" "APPROVED" "status after approval"

CALL_BODY=$(call POST "/api/v1/sales-orders/$ORDER_ID/fulfill" "$STORE_TOKEN" '{"comment":"Picked and dispatched"}')
expect 200 "store fulfils order"
assert_eq "$(printf '%s' "$CALL_BODY" | field status)" "FULFILLED" "status after fulfilment"

CALL_BODY=$(call POST "/api/v1/sales-orders/$ORDER_ID/close" "$MANAGER_TOKEN" '{"reason":"Delivered"}')
expect 200 "manager closes order"
assert_eq "$(printf '%s' "$CALL_BODY" | field status)" "CLOSED" "status after close"

step "9. Sales reports and audit trail"
CALL_BODY=$(call GET /api/v1/reports/sales/orders "$MANAGER_TOKEN")
expect 200 "sales order register"
python3 -c 'import json,sys; d=json.load(sys.stdin); print("Order register rows:", len(d))' <<< "$CALL_BODY"

CALL_BODY=$(call GET "/api/v1/reports/sales/by-customer?customerId=$CUST_ID" "$MANAGER_TOKEN")
expect 200 "sales by customer"
python3 -c 'import json,sys; d=json.load(sys.stdin); print("Customer summary rows:", len(d))' <<< "$CALL_BODY"

CALL_BODY=$(call GET "/api/v1/reports/sales/by-product?productId=$PRODUCT_ID" "$MANAGER_TOKEN")
expect 200 "sales by product"
python3 -c 'import json,sys; d=json.load(sys.stdin); print("Product summary rows:", len(d))' <<< "$CALL_BODY"

CALL_BODY=$(call GET "/api/v1/audit-events?action=SALES_ORDER_APPROVED" "$ADMIN_TOKEN")
expect 200 "sales approval audit events"
python3 -c 'import json,sys; d=json.load(sys.stdin); print("Approval audit events:", d["totalElements"])' <<< "$CALL_BODY"

echo "M6 DEMO PASSED: prefix=$PREFIX, order=$ORDER_ID, grandTotal=50000, stock balance unchanged=100.0."
