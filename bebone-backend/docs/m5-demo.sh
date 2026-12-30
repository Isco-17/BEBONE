#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
ADMIN_USER="${ADMIN_USER:-admin}"
ADMIN_PASS="${ADMIN_PASS:-DemoAdmin123!}"
SUFFIX="$(python3 -c 'import uuid; print(uuid.uuid4().hex[:6].upper())')"
PREFIX="M5${SUFFIX}"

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

step "2. Create synthetic location, warehouse, UOMs and product"
CALL_BODY=$(call POST /api/v1/locations "$ADMIN_TOKEN" "{\"code\":\"L-$PREFIX\",\"name\":\"Branch $PREFIX\",\"type\":\"BRANCH\"}")
expect 201 "create location"
LOC_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/warehouses "$ADMIN_TOKEN" \
  "{\"locationId\":$LOC_ID,\"code\":\"WH-$PREFIX\",\"name\":\"Main WH $PREFIX\",\"description\":\"M5 demo depot\",\"address\":\"Lira, Uganda\"}")
expect 201 "create warehouse"
WH_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/categories "$ADMIN_TOKEN" "{\"code\":\"CAT-$PREFIX\",\"name\":\"Category $PREFIX\"}")
expect 201 "create category"
CAT_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/units-of-measure "$ADMIN_TOKEN" \
  "{\"code\":\"BOT-$PREFIX\",\"name\":\"Bottle\",\"dimension\":\"count\"}")
expect 201 "create base UOM"
BASE_UOM=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/units-of-measure "$ADMIN_TOKEN" \
  "{\"code\":\"CTN-$PREFIX\",\"name\":\"Carton of 12\",\"dimension\":\"count\",\"conversionFactorToBase\":12}")
expect 201 "create carton UOM"
CARTON_UOM=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/products "$ADMIN_TOKEN" \
  "{\"sku\":\"SKU-$PREFIX\",\"name\":\"Demo Beverage\",\"categoryId\":$CAT_ID,\"baseUomId\":$BASE_UOM,\"lowStockThreshold\":5}")
expect 201 "create product"
PRODUCT_ID=$(printf '%s' "$CALL_BODY" | field id)

step "3. Create role-based users and grant warehouse OPERATE access"
create_user() {
  local username="$1" password="$2" role="$3" scope="$4" scope_id="${5:-null}"
  CALL_BODY=$(call POST /api/v1/users "$ADMIN_TOKEN" \
    "{\"username\":\"$username\",\"email\":\"$username@example.test\",\"fullName\":\"Demo $role\",\"password\":\"$password\",\"roles\":[{\"roleCode\":\"$role\",\"scopeType\":\"$scope\",\"scopeId\":$scope_id}]}")
  expect 201 "create user $username"
  printf '%s' "$CALL_BODY" | field id
}
OFFICER_ID=$(create_user "m5proc-$SUFFIX" "ProcDemoPass123!" "PROCUREMENT_OFFICER" "GLOBAL")
create_user "m5mgr-$SUFFIX" "MgrDemoPass1234!" "PROCUREMENT_MANAGER" "GLOBAL" >/dev/null
create_user "m5gm-$SUFFIX" "GmDemoPass12345!" "GENERAL_MANAGER" "GLOBAL" >/dev/null
STORE_ID=$(create_user "m5store-$SUFFIX" "StoreDemoPass123!" "INVENTORY_OFFICER" "LOCATION" "$LOC_ID")
create_user "m5aud-$SUFFIX" "AudDemoPass12345!" "AUDITOR" "GLOBAL" >/dev/null

CALL_BODY=$(call POST "/api/v1/warehouses/$WH_ID/users" "$ADMIN_TOKEN" \
  "{\"userId\":$STORE_ID,\"accessLevel\":\"OPERATE\"}")
expect 201 "grant store warehouse access"

login() {
  CALL_BODY=$(call POST /api/v1/auth/login "" "{\"username\":\"$1\",\"password\":\"$2\"}")
  expect 200 "login $1"
  printf '%s' "$CALL_BODY" | field accessToken
}
OFFICER_TOKEN=$(login "m5proc-$SUFFIX" "ProcDemoPass123!")
MANAGER_TOKEN=$(login "m5mgr-$SUFFIX" "MgrDemoPass1234!")
GM_TOKEN=$(login "m5gm-$SUFFIX" "GmDemoPass12345!")
STORE_TOKEN=$(login "m5store-$SUFFIX" "StoreDemoPass123!")
AUDITOR_TOKEN=$(login "m5aud-$SUFFIX" "AudDemoPass12345!")

balance() {
  CALL_BODY=$(call GET "/api/v1/inventory/balances?warehouseId=$WH_ID&productId=$PRODUCT_ID" "$AUDITOR_TOKEN")
  expect 200 "balance query"
  printf '%s' "$CALL_BODY" | python3 -c 'import json,sys; items=json.load(sys.stdin)["items"]; print(items[0]["quantityOnHand"] if items else "0")'
}

step "4. Supplier business identifier and supplier-product link"
CALL_BODY=$(call POST /api/v1/suppliers "$OFFICER_TOKEN" \
  "{\"supplierCode\":\"SUP-$PREFIX\",\"businessName\":\"Verified Supplies $PREFIX\",\"businessIdentifier\":\"TIN-$PREFIX\",\"contactPerson\":\"Jane Doe\",\"phone\":\"+256700000000\",\"email\":\"orders@example.test\",\"address\":\"Lira, Uganda\"}")
expect 201 "create supplier"
assert_eq "$(printf '%s' "$CALL_BODY" | field businessIdentifier)" "TIN-$PREFIX" "business identifier"
SUPPLIER_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST /api/v1/suppliers "$OFFICER_TOKEN" \
  "{\"supplierCode\":\"DUP-$PREFIX\",\"businessName\":\"Duplicate Supplier\",\"businessIdentifier\":\"tin-$PREFIX\"}")
expect 409 "duplicate business identifier rejected"

CALL_BODY=$(call POST "/api/v1/suppliers/$SUPPLIER_ID/products" "$OFFICER_TOKEN" \
  "{\"productId\":$PRODUCT_ID,\"supplierProductCode\":\"VS-$PREFIX\",\"leadTimeDays\":7,\"preferredFlag\":true}")
expect 201 "link supplier product"
CALL_BODY=$(call POST "/api/v1/suppliers/$SUPPLIER_ID/products" "$OFFICER_TOKEN" \
  "{\"productId\":$PRODUCT_ID,\"leadTimeDays\":3}")
expect 409 "duplicate supplier product link rejected"

step "5. Requisition -> approval -> PO -> approval -> issue (no self-approval)"
CALL_BODY=$(call POST /api/v1/purchase-requisitions "$OFFICER_TOKEN" \
  "{\"requiredBy\":\"2027-02-15\",\"justification\":\"Demo replenishment\",\"lines\":[{\"productId\":$PRODUCT_ID,\"quantity\":24,\"baseUomId\":$BASE_UOM}]}")
expect 201 "create requisition"
REQ_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST "/api/v1/purchase-requisitions/$REQ_ID/submit" "$OFFICER_TOKEN")
expect 200 "submit requisition"
CALL_BODY=$(call POST "/api/v1/purchase-requisitions/$REQ_ID/approve" "$OFFICER_TOKEN" '{"comment":"self"}')
expect 403 "requisition self-approval rejected"
CALL_BODY=$(call POST "/api/v1/purchase-requisitions/$REQ_ID/approve" "$MANAGER_TOKEN" '{"comment":"Approved for replenishment"}')
expect 200 "approve requisition"

CALL_BODY=$(call POST /api/v1/purchase-orders "$OFFICER_TOKEN" \
  "{\"supplierId\":$SUPPLIER_ID,\"requisitionId\":$REQ_ID,\"orderDate\":\"2026-12-29\",\"expectedDeliveryDate\":\"2027-01-15\",\"currencyCode\":\"UGX\",\"lines\":[{\"productId\":$PRODUCT_ID,\"orderedQuantity\":24,\"unitPrice\":1000,\"baseUomId\":$BASE_UOM}]}")
expect 201 "create PO from requisition"
assert_eq "$(printf '%s' "$CALL_BODY" | field totalAmount)" "24000.0" "PO total"
PO_ID=$(printf '%s' "$CALL_BODY" | field id)
PO_LINE_ID=$(printf '%s' "$CALL_BODY" | python3 -c 'import json,sys; print(json.load(sys.stdin)["lines"][0]["id"])')

CALL_BODY=$(call POST "/api/v1/purchase-orders/$PO_ID/submit" "$OFFICER_TOKEN")
expect 200 "submit PO"
CALL_BODY=$(call POST "/api/v1/purchase-orders/$PO_ID/approve" "$OFFICER_TOKEN" '{"comment":"self"}')
expect 403 "PO self-approval rejected"
CALL_BODY=$(call POST "/api/v1/purchase-orders/$PO_ID/approve" "$MANAGER_TOKEN" '{"comment":"Approved"}')
expect 200 "approve PO"
CALL_BODY=$(call POST "/api/v1/purchase-orders/$PO_ID/issue" "$OFFICER_TOKEN")
expect 200 "issue PO"

step "6. Partial GRN with rejected goods, idempotency and posted-stock balance"
CALL_BODY=$(call POST /api/v1/goods-receipts "$STORE_TOKEN" \
  "{\"purchaseOrderId\":$PO_ID,\"warehouseId\":$WH_ID,\"supplierDeliveryReference\":\"DEL-$PREFIX-1\",\"supplierInvoiceReference\":\"INV-$PREFIX-1\",\"lines\":[{\"purchaseOrderLineId\":$PO_LINE_ID,\"deliveredQuantity\":24,\"acceptedQuantity\":22,\"rejectedQuantity\":2,\"rejectionReason\":\"Damaged packaging\"}]}")
expect 201 "create partial GRN"
GRN_ID=$(printf '%s' "$CALL_BODY" | field id)

CALL_BODY=$(call POST "/api/v1/goods-receipts/$GRN_ID/post" "$STORE_TOKEN" "" "demo-m5-post-$SUFFIX")
expect 200 "post partial GRN"
assert_eq "$(balance)" "22.0" "balance after partial receipt"
CALL_BODY=$(call POST "/api/v1/goods-receipts/$GRN_ID/post" "$STORE_TOKEN" "" "demo-m5-post-$SUFFIX")
expect 409 "duplicate GRN post rejected"
assert_eq "$(balance)" "22.0" "balance unchanged after duplicate post"

step "7. Controlled PO amendment with reason and reapproval"
CALL_BODY=$(call POST "/api/v1/purchase-orders/$PO_ID/amend" "$OFFICER_TOKEN" \
  "{\"reason\":\"Additional quantity confirmed with supplier\",\"expectedDeliveryDate\":\"2027-01-20\",\"lines\":[{\"productId\":$PRODUCT_ID,\"orderedQuantity\":30,\"unitPrice\":1000,\"baseUomId\":$BASE_UOM}]}")
expect 200 "amend PO"
assert_eq "$(printf '%s' "$CALL_BODY" | field status)" "PENDING_APPROVAL" "amended PO status"
assert_eq "$(printf '%s' "$CALL_BODY" | field amendmentCount)" "1" "amendment count"
CALL_BODY=$(call POST "/api/v1/purchase-orders/$PO_ID/approve" "$MANAGER_TOKEN" '{"comment":"Approved amendment"}')
expect 200 "approve amended PO"
CALL_BODY=$(call POST "/api/v1/purchase-orders/$PO_ID/issue" "$OFFICER_TOKEN")
expect 200 "re-issue amended PO"

step "8. Over-delivery override, authorised reversal and posted-GRN immutability"
OVER_LINE="{\"purchaseOrderLineId\":$PO_LINE_ID,\"deliveredQuantity\":10,\"acceptedQuantity\":8,\"rejectedQuantity\":2,\"rejectionReason\":\"Carton damage\"}"
CALL_BODY=$(call POST /api/v1/goods-receipts "$STORE_TOKEN" \
  "{\"purchaseOrderId\":$PO_ID,\"warehouseId\":$WH_ID,\"overDeliveryOverride\":true,\"overrideReason\":\"Self-override\",\"lines\":[$OVER_LINE]}")
expect 403 "store over-delivery override rejected"
CALL_BODY=$(call POST /api/v1/goods-receipts "$STORE_TOKEN" \
  "{\"purchaseOrderId\":$PO_ID,\"warehouseId\":$WH_ID,\"lines\":[$OVER_LINE]}")
expect 409 "over-delivery without override rejected"
CALL_BODY=$(call POST /api/v1/goods-receipts "$ADMIN_TOKEN" \
  "{\"purchaseOrderId\":$PO_ID,\"warehouseId\":$WH_ID,\"supplierDeliveryReference\":\"DEL-$PREFIX-2\",\"overDeliveryOverride\":true,\"overrideReason\":\"Replacement cartons authorised by administrator\",\"lines\":[$OVER_LINE]}")
expect 201 "authorised over-delivery GRN"
OVER_GRN_ID=$(printf '%s' "$CALL_BODY" | field id)
CALL_BODY=$(call POST "/api/v1/goods-receipts/$OVER_GRN_ID/post" "$ADMIN_TOKEN" "" "demo-m5-over-$SUFFIX")
expect 200 "post over-delivery GRN"
assert_eq "$(balance)" "30.0" "balance after over-delivery receipt"

CALL_BODY=$(call POST "/api/v1/goods-receipts/$OVER_GRN_ID/reverse" "$ADMIN_TOKEN" '{"reason":"Mis-keyed delivery note"}')
expect 200 "reverse posted GRN"
assert_eq "$(balance)" "22.0" "balance after reversal"
CALL_BODY=$(call POST "/api/v1/goods-receipts/$OVER_GRN_ID/reverse" "$ADMIN_TOKEN" '{"reason":"Again"}')
expect 409 "second reversal rejected"

step "9. Administrative close blocks further receipts"
CALL_BODY=$(call POST "/api/v1/purchase-orders/$PO_ID/close" "$OFFICER_TOKEN" '{"reason":"Remaining balance no longer required"}')
expect 200 "close PO"
CALL_BODY=$(call POST /api/v1/goods-receipts "$STORE_TOKEN" \
  "{\"purchaseOrderId\":$PO_ID,\"warehouseId\":$WH_ID,\"lines\":[{\"purchaseOrderLineId\":$PO_LINE_ID,\"deliveredQuantity\":1,\"acceptedQuantity\":1,\"rejectedQuantity\":0}]}")
expect 409 "receipt against closed PO rejected"

step "10. Direct high-value purchase approval threshold and UOM conversion"
CALL_BODY=$(call POST /api/v1/purchase-orders "$OFFICER_TOKEN" \
  "{\"supplierId\":$SUPPLIER_ID,\"orderDate\":\"2026-12-29\",\"expectedDeliveryDate\":\"2027-01-15\",\"currencyCode\":\"UGX\",\"lines\":[{\"productId\":$PRODUCT_ID,\"orderedQuantity\":1,\"unitPrice\":150000000,\"baseUomId\":$BASE_UOM}]}")
expect 201 "create direct high-value PO"
HV_PO_ID=$(printf '%s' "$CALL_BODY" | field id)
CALL_BODY=$(call POST "/api/v1/purchase-orders/$HV_PO_ID/submit" "$OFFICER_TOKEN")
expect 200 "submit high-value PO"
CALL_BODY=$(call POST "/api/v1/purchase-orders/$HV_PO_ID/approve" "$MANAGER_TOKEN" '{"comment":"Approve"}')
expect 403 "high-value approval below threshold authority rejected"
CALL_BODY=$(call POST "/api/v1/purchase-orders/$HV_PO_ID/reject" "$MANAGER_TOKEN" '{"comment":"Exceeds delegated authority"}')
expect 200 "manager returns high-value PO for correction"
CALL_BODY=$(call POST "/api/v1/purchase-orders/$HV_PO_ID/submit" "$OFFICER_TOKEN")
expect 200 "resubmit high-value PO"
CALL_BODY=$(call POST "/api/v1/purchase-orders/$HV_PO_ID/approve" "$GM_TOKEN" '{"comment":"High-value approved"}')
expect 200 "general manager approves high-value PO"
CALL_BODY=$(call POST "/api/v1/purchase-orders/$HV_PO_ID/issue" "$OFFICER_TOKEN")
expect 200 "issue high-value PO"
CALL_BODY=$(call POST /api/v1/goods-receipts "$STORE_TOKEN" \
  "{\"purchaseOrderId\":$HV_PO_ID,\"warehouseId\":$WH_ID,\"lines\":[{\"purchaseOrderLineId\":$(printf '%s' "$CALL_BODY" | python3 -c 'import json,sys; print(json.load(sys.stdin)["lines"][0]["id"])'),\"deliveredQuantity\":1,\"acceptedQuantity\":1,\"rejectedQuantity\":0,\"uomId\":$CARTON_UOM}]}")
expect 409 "carton (12 base units) against 1-unit PO rejected"

step "11. Reports, approval history and audit trail"
CALL_BODY=$(call GET "/api/v1/reports/procurement/open-orders" "$AUDITOR_TOKEN")
expect 200 "open orders report"
CALL_BODY=$(call GET "/api/v1/reports/procurement/supplier-history?supplierId=$SUPPLIER_ID" "$AUDITOR_TOKEN")
expect 200 "supplier history report"
echo "$CALL_BODY" | python3 -c 'import json,sys; r=json.load(sys.stdin)[0]; print("Received value:", r["totalReceivedValue"])'
CALL_BODY=$(call GET "/api/v1/reports/procurement/receipts?warehouseId=$WH_ID" "$STORE_TOKEN")
expect 200 "warehouse-scoped receipts report"
CALL_BODY=$(call GET "/api/v1/procurement/approval-events?documentType=PURCHASE_ORDER" "$AUDITOR_TOKEN")
expect 200 "approval events"
echo "$CALL_BODY" | python3 -c 'import json,sys; d=json.load(sys.stdin); print("PO approval events:", [e["action"] for e in d])'
CALL_BODY=$(call GET "/api/v1/audit-events?entityType=GOODS_RECEIPT" "$ADMIN_TOKEN")
expect 200 "goods receipt audit events"
echo "$CALL_BODY" | python3 -c 'import json,sys; print("GRN audit events:", json.load(sys.stdin)["totalElements"])'

echo "M5 DEMO PASSED: prefix=$PREFIX, final balance=$(balance), GRN immutability/reversal and all controls verified."
