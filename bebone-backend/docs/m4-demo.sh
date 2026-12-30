#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
ADMIN_USER="${ADMIN_USER:-admin}"
ADMIN_PASS="${ADMIN_PASS:-DemoAdmin123!}"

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

step "2. Create synthetic location and two warehouses"
CALL_BODY=$(call POST /api/v1/locations "$ADMIN_TOKEN" '{"code":"LIRA","name":"Lira Branch","type":"BRANCH"}')
expect 201 "create location"
LOC_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/warehouses "$ADMIN_TOKEN" \
  "{\"locationId\":$LOC_ID,\"code\":\"MAIN\",\"name\":\"Main Warehouse\",\"description\":\"Primary depot\",\"address\":\"Lira, Uganda\"}")
expect 201 "create Main Warehouse"
MAIN_WH=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/warehouses "$ADMIN_TOKEN" \
  "{\"locationId\":$LOC_ID,\"code\":\"DIST\",\"name\":\"Distribution Warehouse\",\"description\":\"Distribution depot\",\"address\":\"Lira, Uganda\"}")
expect 201 "create Distribution Warehouse"
DIST_WH=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST "/api/v1/warehouses/$MAIN_WH/locations" "$ADMIN_TOKEN" \
  '{"code":"BIN-A1","name":"Bin A1"}')
expect 201 "create storage location"

step "3. Create synthetic catalogue (category, UOM, product)"
CALL_BODY=$(call POST /api/v1/categories "$ADMIN_TOKEN" '{"code":"WINE","name":"Wine"}')
expect 201 "create category"
CAT_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/units-of-measure "$ADMIN_TOKEN" '{"code":"BOTTLE","name":"Bottle","dimension":"count"}')
expect 201 "create UOM"
UOM_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/products "$ADMIN_TOKEN" \
  "{\"sku\":\"BEB-WINE-001\",\"name\":\"Demo Wine\",\"categoryId\":$CAT_ID,\"baseUomId\":$UOM_ID,\"lowStockThreshold\":10}")
expect 201 "create product"
PRODUCT_ID=$(printf '%s' "$CALL_BODY" | field id)

step "4. Create officer, manager and auditor; assign warehouse access"
CALL_BODY=$(call POST /api/v1/users "$ADMIN_TOKEN" \
  "{\"username\":\"m4officer\",\"email\":\"m4officer@example.test\",\"fullName\":\"Demo Officer\",\"password\":\"OfficerPass123!\",\"roles\":[{\"roleCode\":\"INVENTORY_OFFICER\",\"scopeType\":\"LOCATION\",\"scopeId\":$LOC_ID}]}")
expect 201 "create officer"
OFFICER_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/users "$ADMIN_TOKEN" \
  '{"username":"m4manager","email":"m4manager@example.test","fullName":"Demo Manager","password":"ManagerPass123!","roles":[{"roleCode":"GENERAL_MANAGER","scopeType":"GLOBAL"}]}')
expect 201 "create manager"

CALL_BODY=$(call POST /api/v1/users "$ADMIN_TOKEN" \
  '{"username":"m4auditor","email":"m4auditor@example.test","fullName":"Demo Auditor","password":"AuditorPass123!","roles":[{"roleCode":"AUDITOR","scopeType":"GLOBAL"}]}')
expect 201 "create auditor"

for WH in "$MAIN_WH" "$DIST_WH"; do
  CALL_BODY=$(call POST "/api/v1/warehouses/$WH/users" "$ADMIN_TOKEN" \
    "{\"userId\":$OFFICER_ID,\"accessLevel\":\"OPERATE\"}")
  expect 201 "assign officer access to warehouse $WH"
done

CALL_BODY=$(call POST /api/v1/auth/login "" '{"username":"m4officer","password":"OfficerPass123!"}')
expect 200 "officer login"
OFFICER_TOKEN=$(printf '%s' "$CALL_BODY" | field accessToken)

CALL_BODY=$(call POST /api/v1/auth/login "" '{"username":"m4manager","password":"ManagerPass123!"}')
expect 200 "manager login"
MANAGER_TOKEN=$(printf '%s' "$CALL_BODY" | field accessToken)

balance() {
  CALL_BODY=$(call GET "/api/v1/inventory/balances?warehouseId=$1&productId=$PRODUCT_ID" "$OFFICER_TOKEN")
  expect 200 "balance query"
  printf '%s' "$CALL_BODY" | python3 -c 'import json,sys; items=json.load(sys.stdin)["items"]; print(items[0]["quantityOnHand"] if items else "0")'
}

step "5. Post opening receipt of 100 into Main Warehouse"
CALL_BODY=$(call POST /api/v1/inventory/receipts "$OFFICER_TOKEN" \
  "{\"productId\":$PRODUCT_ID,\"warehouseId\":$MAIN_WH,\"quantity\":100,\"sourceReference\":\"DEMO-PO-001\",\"reason\":\"Opening balance\"}" \
  "demo-opening-receipt")
expect 201 "opening receipt"
assert_eq "$(balance "$MAIN_WH")" "100.0" "Main balance after receipt"

step "6. Issue 15 units"
CALL_BODY=$(call POST /api/v1/inventory/issues "$OFFICER_TOKEN" \
  "{\"productId\":$PRODUCT_ID,\"warehouseId\":$MAIN_WH,\"quantity\":15,\"sourceReference\":\"DEMO-ISSUE-001\",\"reason\":\"Store issue\"}")
expect 201 "issue 15"
assert_eq "$(balance "$MAIN_WH")" "85.0" "Main balance after issue"

step "7. Transfer 20 units to Distribution Warehouse"
CALL_BODY=$(call POST /api/v1/inventory/transfers "$OFFICER_TOKEN" \
  "{\"sourceWarehouseId\":$MAIN_WH,\"destinationWarehouseId\":$DIST_WH,\"lines\":[{\"productId\":$PRODUCT_ID,\"quantity\":20}],\"sourceReference\":\"DEMO-TRF-001\",\"reason\":\"Distribution replenishment\"}" \
  "demo-transfer")
expect 201 "transfer 20"
assert_eq "$(balance "$MAIN_WH")" "65.0" "Main balance after transfer"
assert_eq "$(balance "$DIST_WH")" "20.0" "Distribution balance after transfer"

step "8. Attempt to issue more than available stock (expect 409 INSUFFICIENT_STOCK)"
CALL_BODY=$(call POST /api/v1/inventory/issues "$OFFICER_TOKEN" \
  "{\"productId\":$PRODUCT_ID,\"warehouseId\":$MAIN_WH,\"quantity\":999,\"sourceReference\":\"DEMO-ISSUE-BAD\",\"reason\":\"Over-issue attempt\"}")
expect 409 "over-issue rejection"
assert_eq "$(printf '%s' "$CALL_BODY" | field code)" "INSUFFICIENT_STOCK" "error code"
assert_eq "$(balance "$MAIN_WH")" "65.0" "Main balance unchanged after rejection"

step "9. Post authorised adjustment with reason and reference"
CALL_BODY=$(call POST /api/v1/inventory/adjustments "$MANAGER_TOKEN" \
  "{\"productId\":$PRODUCT_ID,\"warehouseId\":$MAIN_WH,\"quantityDelta\":2,\"sourceReference\":\"DEMO-ADJ-001\",\"reason\":\"Approved cycle-count correction\"}" \
  "demo-adjustment")
expect 201 "authorised adjustment"
assert_eq "$(balance "$MAIN_WH")" "67.0" "Main balance after adjustment"

step "10. Configure warehouse threshold and run reports"
CALL_BODY=$(call PUT "/api/v1/warehouses/$MAIN_WH/products/$PRODUCT_ID/low-stock-threshold" "$ADMIN_TOKEN" \
  '{"lowStockThreshold":70}')
expect 200 "configure low-stock threshold"

CALL_BODY=$(call GET "/api/v1/reports/inventory/stock-on-hand" "$OFFICER_TOKEN")
expect 200 "stock-on-hand report"
echo "$CALL_BODY" | python3 -c 'import json,sys; d=json.load(sys.stdin); print("Stock-on-hand lines:", [(l["warehouseCode"], l["quantityOnHand"]) for l in d["lines"]])'

CALL_BODY=$(call GET "/api/v1/reports/inventory/movement-history?size=50" "$OFFICER_TOKEN")
expect 200 "movement-history report"
echo "$CALL_BODY" | python3 -c 'import json,sys; d=json.load(sys.stdin); print("Posted movements:", d["totalElements"]); print("References:", [m["reference"] for m in d["items"]])'

CALL_BODY=$(call GET "/api/v1/reports/inventory/low-stock" "$OFFICER_TOKEN")
expect 200 "low-stock report"
echo "$CALL_BODY" | python3 -c 'import json,sys; d=json.load(sys.stdin); print("Low-stock items:", [(l["warehouseCode"], l["quantityOnHand"], l["lowStockThreshold"]) for l in d])'

CALL_BODY=$(call GET /api/v1/inventory/reconciliation "$OFFICER_TOKEN")
expect 200 "reconciliation"
assert_eq "$(printf '%s' "$CALL_BODY" | field discrepancyCount)" "0" "reconciliation discrepancies"

CALL_BODY=$(call GET "/api/v1/audit-events?action=STOCK_MOVEMENT_POSTED" "$ADMIN_TOKEN")
expect 200 "audit events"
echo "$CALL_BODY" | python3 -c 'import json,sys; d=json.load(sys.stdin); print("Stock posting audit events:", d["totalElements"])'

echo "M4 DEMO PASSED: Main=67, Distribution=20, ledger reconciled with 0 discrepancies."
