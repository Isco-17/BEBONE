#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
ADMIN_USER="${ADMIN_USER:-admin}"
ADMIN_PASS="${ADMIN_PASS:-DemoAdmin123!}"
SUFFIX="$(python3 -c 'import uuid; print(uuid.uuid4().hex[:6].upper())')"
PREFIX="M7${SUFFIX}"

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

step "2. Create synthetic location, warehouse, UOM, products and users"
CALL_BODY=$(call POST /api/v1/locations "$ADMIN_TOKEN" "{\"code\":\"L-$PREFIX\",\"name\":\"Branch $PREFIX\",\"type\":\"BRANCH\"}")
expect 201 "create location"
LOC_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/warehouses "$ADMIN_TOKEN" \
  "{\"locationId\":$LOC_ID,\"code\":\"WH-$PREFIX\",\"name\":\"Distribution WH $PREFIX\",\"description\":\"M7 demo depot\",\"address\":\"Lira, Uganda\"}")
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
  "{\"sku\":\"SKU-A-$PREFIX\",\"name\":\"Demo Wine A\",\"categoryId\":$CAT_ID,\"baseUomId\":$BASE_UOM,\"lowStockThreshold\":5}")
expect 201 "create product A"
PRODUCT_A=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/products "$ADMIN_TOKEN" \
  "{\"sku\":\"SKU-B-$PREFIX\",\"name\":\"Demo Wine B\",\"categoryId\":$CAT_ID,\"baseUomId\":$BASE_UOM,\"lowStockThreshold\":5}")
expect 201 "create product B"
PRODUCT_B=$(printf '%s' "$CALL_BODY" | field id)

create_user() {
  local username="$1" password="$2" role="$3" scope="$4" scope_id="${5:-null}"
  CALL_BODY=$(call POST /api/v1/users "$ADMIN_TOKEN" \
    "{\"username\":\"$username\",\"email\":\"$username@example.test\",\"fullName\":\"M7 $role\",\"password\":\"$password\",\"roles\":[{\"roleCode\":\"$role\",\"scopeType\":\"$scope\",\"scopeId\":$scope_id}]}")
  expect 201 "create $username"
  printf '%s' "$CALL_BODY" | field id
}
SALES_ID=$(create_user "sal-$PREFIX" "SalesPass1234!" "SALES_OFFICER" "LOCATION" "$LOC_ID")
MANAGER_ID=$(create_user "mgr-$PREFIX" "ManagerPass123!" "SALES_MANAGER" "GLOBAL")
STORE_ID=$(create_user "sto-$PREFIX" "StorePass12345!" "INVENTORY_OFFICER" "LOCATION" "$LOC_ID")
AUDIT_ID=$(create_user "aud-$PREFIX" "AuditPass12345!" "AUDITOR" "GLOBAL")

for USER_ID in "$SALES_ID" "$STORE_ID"; do
  CALL_BODY=$(call POST "/api/v1/warehouses/$WH_ID/users" "$ADMIN_TOKEN" \
    "{\"userId\":$USER_ID,\"accessLevel\":\"OPERATE\"}")
  expect 201 "grant warehouse OPERATE to $USER_ID"
done

login() {
  CALL_BODY=$(call POST /api/v1/auth/login "" "{\"username\":\"$1\",\"password\":\"$2\"}")
  expect 200 "login $1"
  printf '%s' "$CALL_BODY" | field accessToken
}
SALES_TOKEN=$(login "sal-$PREFIX" "SalesPass1234!")
MANAGER_TOKEN=$(login "mgr-$PREFIX" "ManagerPass123!")
STORE_TOKEN=$(login "sto-$PREFIX" "StorePass12345!")
AUDIT_TOKEN=$(login "aud-$PREFIX" "AuditPass12345!")

balance() {
  CALL_BODY=$(call GET "/api/v1/inventory/balances?warehouseId=$WH_ID&productId=$1" "$STORE_TOKEN")
  expect 200 "balance query"
  printf '%s' "$CALL_BODY" | python3 -c 'import json,sys; items=json.load(sys.stdin)["items"]; print(items[0]["quantityOnHand"] if items else "0")'
}

step "3. Seed 100 units of each product through the inventory ledger"
CALL_BODY=$(call POST /api/v1/inventory/receipts "$STORE_TOKEN" \
  "{\"productId\":$PRODUCT_A,\"warehouseId\":$WH_ID,\"quantity\":100,\"sourceReference\":\"M7-SEED-A-$PREFIX\",\"reason\":\"Demo opening stock\"}" \
  "m7-seed-a-$PREFIX")
expect 201 "opening receipt A"
CALL_BODY=$(call POST /api/v1/inventory/receipts "$STORE_TOKEN" \
  "{\"productId\":$PRODUCT_B,\"warehouseId\":$WH_ID,\"quantity\":100,\"sourceReference\":\"M7-SEED-B-$PREFIX\",\"reason\":\"Demo opening stock\"}" \
  "m7-seed-b-$PREFIX")
expect 201 "opening receipt B"
assert_eq "$(balance "$PRODUCT_A")" "100.0" "balance A after seed"
assert_eq "$(balance "$PRODUCT_B")" "100.0" "balance B after seed"

step "4. Approved sales order with two product lines"
CALL_BODY=$(call POST /api/v1/customers "$SALES_TOKEN" \
  "{\"customerCode\":\"CUST-$PREFIX\",\"name\":\"Demo Customer $PREFIX\",\"customerType\":\"BUSINESS\",\"phone\":\"+256700000001\",\"taxIdentifier\":\"TIN-$PREFIX\",\"creditLimit\":1000000}")
expect 201 "create customer"
CUST_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/price-lists "$ADMIN_TOKEN" \
  "{\"code\":\"PL-$PREFIX\",\"name\":\"Standard $PREFIX\",\"currencyCode\":\"UGX\",\"validFrom\":\"2026-01-01\"}")
expect 201 "create price list"
PL_ID=$(printf '%s' "$CALL_BODY" | field id)
for PRODUCT in "$PRODUCT_A" "$PRODUCT_B"; do
  CALL_BODY=$(call POST "/api/v1/price-lists/$PL_ID/items" "$ADMIN_TOKEN" \
    "{\"productId\":$PRODUCT,\"unitPrice\":5000,\"validFrom\":\"2026-01-01\"}")
  expect 201 "add product price"
done

CALL_BODY=$(call POST /api/v1/sales-orders "$SALES_TOKEN" \
  "{\"customerId\":$CUST_ID,\"warehouseId\":$WH_ID,\"priceListId\":$PL_ID,\"orderDate\":\"2026-12-30\",\"sourceReference\":\"M7-SO-$PREFIX\",\"lines\":[{\"productId\":$PRODUCT_A,\"orderedQuantity\":10,\"unitOfMeasureId\":$BASE_UOM,\"unitPrice\":5000,\"discountAmount\":0},{\"productId\":$PRODUCT_B,\"orderedQuantity\":10,\"unitOfMeasureId\":$BASE_UOM,\"unitPrice\":5000,\"discountAmount\":0}]}")
expect 201 "create draft sales order"
ORDER_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST "/api/v1/sales-orders/$ORDER_ID/submit" "$SALES_TOKEN" '{"comment":"Submit"}')
expect 200 "submit sales order"
CALL_BODY=$(call POST "/api/v1/sales-orders/$ORDER_ID/approve" "$MANAGER_TOKEN" '{"comment":"Approved"}')
expect 200 "approve sales order"
CALL_BODY=$(call GET "/api/v1/sales-orders/$ORDER_ID" "$AUDIT_TOKEN")
expect 200 "get sales order lines"
ORDER_LINE_A=$(printf '%s' "$CALL_BODY" | python3 -c 'import json,sys; print(json.load(sys.stdin)["lines"][0]["id"])')
ORDER_LINE_B=$(printf '%s' "$CALL_BODY" | python3 -c 'import json,sys; print(json.load(sys.stdin)["lines"][1]["id"])')

step "5. Fulfilment task, picking with shortage and packing"
CALL_BODY=$(call POST /api/v1/fulfilment/tasks "$STORE_TOKEN" \
  "{\"salesOrderId\":$ORDER_ID,\"warehouseId\":$WH_ID,\"assignedToUserId\":$STORE_ID,\"notes\":\"M7 demo task\",\"lines\":[{\"salesOrderLineId\":$ORDER_LINE_A,\"requestedQuantity\":10},{\"salesOrderLineId\":$ORDER_LINE_B,\"requestedQuantity\":10}]}")
expect 201 "create fulfilment task"
TASK_ID=$(printf '%s' "$CALL_BODY" | field id)
TASK_LINE_A=$(printf '%s' "$CALL_BODY" | python3 -c 'import json,sys; print(json.load(sys.stdin)["lines"][0]["id"])')
TASK_LINE_B=$(printf '%s' "$CALL_BODY" | python3 -c 'import json,sys; print(json.load(sys.stdin)["lines"][1]["id"])')

CALL_BODY=$(call POST "/api/v1/fulfilment/tasks/$TASK_ID/release" "$STORE_TOKEN")
expect 200 "release task"
CALL_BODY=$(call POST "/api/v1/fulfilment/tasks/$TASK_ID/pick" "$STORE_TOKEN" \
  "{\"lines\":[{\"fulfilmentTaskLineId\":$TASK_LINE_A,\"pickedQuantity\":10,\"shortageQuantity\":0},{\"fulfilmentTaskLineId\":$TASK_LINE_B,\"pickedQuantity\":7,\"shortageQuantity\":3,\"notes\":\"3 units short\"}]}")
expect 200 "record picking with shortage"
CALL_BODY=$(call POST "/api/v1/fulfilment/tasks/$TASK_ID/pack" "$STORE_TOKEN" \
  "{\"lines\":[{\"fulfilmentTaskLineId\":$TASK_LINE_A,\"packedQuantity\":10},{\"fulfilmentTaskLineId\":$TASK_LINE_B,\"packedQuantity\":7}]}")
expect 200 "record packing"

step "6. Consignment, dispatch idempotency and single inventory issue"
CALL_BODY=$(call POST /api/v1/consignments "$STORE_TOKEN" \
  "{\"salesOrderId\":$ORDER_ID,\"warehouseId\":$WH_ID,\"fulfilmentTaskId\":$TASK_ID,\"carrierName\":\"BEB Logistics\",\"vehicleReference\":\"UG-1234-AB\",\"driverName\":\"Samuel Okello\",\"driverContact\":\"+256700000099\",\"destinationAddress\":\"Lira, Uganda\",\"lines\":[{\"salesOrderLineId\":$ORDER_LINE_A,\"fulfilmentTaskLineId\":$TASK_LINE_A,\"quantity\":10},{\"salesOrderLineId\":$ORDER_LINE_B,\"fulfilmentTaskLineId\":$TASK_LINE_B,\"quantity\":7}]}")
expect 201 "create consignment"
CONSIGNMENT_ID=$(printf '%s' "$CALL_BODY" | field id)
CONSIGNMENT_NO=$(printf '%s' "$CALL_BODY" | field consignmentNumber)
CON_LINE_A=$(printf '%s' "$CALL_BODY" | python3 -c 'import json,sys; print(json.load(sys.stdin)["lines"][0]["id"])')
CON_LINE_B=$(printf '%s' "$CALL_BODY" | python3 -c 'import json,sys; print(json.load(sys.stdin)["lines"][1]["id"])')

assert_eq "$(printf '%s' "$CALL_BODY" | field status)" "READY_FOR_DISPATCH" "consignment ready status"
DISPATCH_KEY="m7-dispatch-$PREFIX"
CALL_BODY=$(call POST "/api/v1/consignments/$CONSIGNMENT_ID/dispatch" "$STORE_TOKEN" \
  "{\"dispatchReference\":\"DSP-$PREFIX\"}" "$DISPATCH_KEY")
expect 200 "dispatch consignment"
assert_eq "$(printf '%s' "$CALL_BODY" | field status)" "DISPATCHED" "status after dispatch"
CALL_BODY=$(call POST "/api/v1/consignments/$CONSIGNMENT_ID/dispatch" "$STORE_TOKEN" \
  "{\"dispatchReference\":\"DSP-$PREFIX\"}" "$DISPATCH_KEY")
expect 200 "idempotent dispatch retry"

CALL_BODY=$(call GET "/api/v1/inventory/movements?movementType=ISSUE&sourceReference=DSP-$PREFIX" "$AUDIT_TOKEN")
expect 200 "query ISSUE movements"
assert_eq "$(printf '%s' "$CALL_BODY" | field totalElements)" "2" "ISSUE movement count"
assert_eq "$(balance "$PRODUCT_A")" "90.0" "balance A after dispatch"
assert_eq "$(balance "$PRODUCT_B")" "93.0" "balance B after dispatch"

step "7. Partial delivery with POD reference, then completion attempt"
CALL_BODY=$(call POST "/api/v1/consignments/$CONSIGNMENT_ID/delivery-attempts" "$STORE_TOKEN" \
  "{\"status\":\"PARTIAL\",\"outcomeNotes\":\"Customer storage full\",\"failureReason\":\"Customer storage full\",\"recipientName\":\"Jane Doe\",\"lines\":[{\"consignmentLineId\":$CON_LINE_A,\"deliveredQuantity\":10,\"undeliveredQuantity\":0},{\"consignmentLineId\":$CON_LINE_B,\"deliveredQuantity\":5,\"undeliveredQuantity\":2}],\"proofOfDelivery\":{\"evidenceType\":\"PAPER_SIGNATURE\",\"evidenceReference\":\"POD-$PREFIX\",\"recipientName\":\"Jane Doe\"}}")
expect 201 "record partial delivery attempt"

CALL_BODY=$(call GET "/api/v1/consignments/$CONSIGNMENT_ID/proofs-of-delivery" "$AUDIT_TOKEN")
expect 200 "query POD metadata"
python3 -c 'import json,sys; items=json.load(sys.stdin); assert any(i["evidenceReference"]=="POD-'"$PREFIX"'" for i in items), items' <<< "$CALL_BODY"

CALL_BODY=$(call POST "/api/v1/consignments/$CONSIGNMENT_ID/delivery-attempts" "$STORE_TOKEN" \
  "{\"status\":\"SUCCESSFUL\",\"recipientName\":\"Jane Doe\",\"lines\":[{\"consignmentLineId\":$CON_LINE_B,\"deliveredQuantity\":2,\"undeliveredQuantity\":0}]}")
expect 201 "record completion delivery attempt"
CALL_BODY=$(call GET "/api/v1/consignments/$CONSIGNMENT_ID" "$AUDIT_TOKEN")
expect 200 "get consignment"
assert_eq "$(printf '%s' "$CALL_BODY" | field status)" "DELIVERED" "consignment status after completion"

step "8. Customer return: receive, inspect and idempotent restock posting"
CALL_BODY=$(call POST /api/v1/returns "$STORE_TOKEN" \
  "{\"salesOrderId\":$ORDER_ID,\"consignmentId\":$CONSIGNMENT_ID,\"warehouseId\":$WH_ID,\"reason\":\"Unopened and damaged units returned\",\"lines\":[{\"salesOrderLineId\":$ORDER_LINE_A,\"consignmentLineId\":$CON_LINE_A,\"productId\":$PRODUCT_A,\"unitOfMeasureId\":$BASE_UOM,\"requestedQuantity\":4}]}")
expect 201 "open return case"
RETURN_ID=$(printf '%s' "$CALL_BODY" | field id)
RETURN_LINE_ID=$(printf '%s' "$CALL_BODY" | python3 -c 'import json,sys; print(json.load(sys.stdin)["lines"][0]["id"])')

CALL_BODY=$(call POST "/api/v1/returns/$RETURN_ID/receive" "$STORE_TOKEN" \
  "{\"lines\":[{\"returnCaseLineId\":$RETURN_LINE_ID,\"receivedQuantity\":4}]}")
expect 200 "receive return goods"
assert_eq "$(balance "$PRODUCT_A")" "90.0" "balance A unchanged on receipt"
CALL_BODY=$(call POST "/api/v1/returns/$RETURN_ID/inspect" "$STORE_TOKEN" \
  "{\"lines\":[{\"returnCaseLineId\":$RETURN_LINE_ID,\"inspectedQuantity\":4,\"disposition\":\"RESTOCK\",\"approvedRestockQuantity\":2,\"conditionNotes\":\"2 sellable, 2 damaged\"}]}")
expect 200 "inspect return goods"

RETURN_KEY="m7-return-post-$PREFIX"
CALL_BODY=$(call POST "/api/v1/returns/$RETURN_ID/post" "$ADMIN_TOKEN" "" "$RETURN_KEY")
expect 200 "post approved restock"
CALL_BODY=$(call POST "/api/v1/returns/$RETURN_ID/post" "$ADMIN_TOKEN" "" "$RETURN_KEY")
expect 200 "idempotent return post retry"
assert_eq "$(balance "$PRODUCT_A")" "92.0" "balance A after restock"
CALL_BODY=$(call POST "/api/v1/returns/$RETURN_ID/close" "$STORE_TOKEN" '{"reason":"Processed"}')
expect 200 "close return case"

step "9. Reports and audit trail"
CALL_BODY=$(call GET "/api/v1/reports/distribution/dispatches?warehouseId=$WH_ID&from=2020-01-01T00:00:00Z" "$AUDIT_TOKEN")
expect 200 "dispatch report"
python3 -c 'import json,sys; rows=json.load(sys.stdin); assert any(r["consignmentNumber"]=="'"$CONSIGNMENT_NO"'" for r in rows), rows' <<< "$CALL_BODY"
CALL_BODY=$(call GET "/api/v1/reports/distribution/exceptions?warehouseId=$WH_ID" "$AUDIT_TOKEN")
expect 200 "exceptions report"
python3 -c 'import json,sys; assert len(json.load(sys.stdin))>=1' <<< "$CALL_BODY"
CALL_BODY=$(call GET "/api/v1/reports/distribution/returns?warehouseId=$WH_ID" "$AUDIT_TOKEN")
expect 200 "returns report"
python3 -c 'import json,sys; rows=json.load(sys.stdin); assert any(str(r["postedRestockQuantity"]).startswith("2") for r in rows), rows' <<< "$CALL_BODY"
CALL_BODY=$(call GET "/api/v1/audit-events?action=DISTRIBUTION_DISPATCHED" "$AUDIT_TOKEN")
expect 200 "distribution audit events"
python3 -c 'import json,sys; assert json.load(sys.stdin)["totalElements"]>=1' <<< "$CALL_BODY"

echo "M7 DEMO PASSED: prefix=$PREFIX, order=$ORDER_ID, consignment=$CONSIGNMENT_NO, balanceA=92.0, balanceB=93.0."
