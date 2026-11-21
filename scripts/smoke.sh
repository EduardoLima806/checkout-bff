#!/usr/bin/env bash
# Smoke/E2E da API contra o docker compose (techspec → E2E Tests).
#
#   docker compose up --build -d
#   ./scripts/smoke.sh                 # BASE_URL=http://localhost:8080 por padrão
#
# Cenários: sucesso com cartão, sucesso com Pix, recusa 0002 (e nova tentativa no mesmo
# carrinho), recusa Pix, cartão do exemplo do desafio (Luhn), carrinho inexistente, slug
# inválido e pagamento duplicado. Sai com código != 0 se qualquer verificação divergir.
# Requer: bash, curl e jq.

set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
POLL_INTERVAL="${POLL_INTERVAL:-1}"     # polling recomendado: 1 s ...
POLL_MAX_ATTEMPTS="${POLL_MAX_ATTEMPTS:-15}" # ... no máximo 15 tentativas
READY_TIMEOUT="${READY_TIMEOUT:-180}"

APPROVED_CARD="4242424242424242"
DECLINED_CARD="4000000000000002"
CHALLENGE_CARD="4111111111114242" # exemplo do PDF do desafio: falha no Luhn
CREDIT="Cartão de Crédito"
DEBIT="Cartão de Débito"
PIX="Pix"

for cmd in curl jq; do
  command -v "$cmd" >/dev/null || { echo "Requer '$cmd' instalado." >&2; exit 2; }
done

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

if [[ -t 1 ]]; then GREEN=$'\e[32m'; RED=$'\e[31m'; BOLD=$'\e[1m'; RESET=$'\e[0m'
else GREEN=""; RED=""; BOLD=""; RESET=""; fi

FAILURES=0
CHECKS=0
STATUS=""
BODY=""

scenario() { printf '\n%s▶ %s%s\n' "$BOLD" "$1" "$RESET"; }

pass() { CHECKS=$((CHECKS + 1)); printf '  %s✔%s %s\n' "$GREEN" "$RESET" "$1"; }

fail() {
  CHECKS=$((CHECKS + 1)); FAILURES=$((FAILURES + 1))
  printf '  %s✘ %s%s\n' "$RED" "$1" "$RESET"
  printf '    HTTP %s: %s\n' "$STATUS" "$BODY"
}

# request MÉTODO PATH [CORPO] [HEADER...] → define STATUS e BODY
request() {
  local method="$1" path="$2" body="${3:-}"
  shift 3 || shift $#
  local args=(-sS -o "$WORK_DIR/body" -w '%{http_code}' -X "$method" "$BASE_URL$path"
    -H 'Accept: application/json')
  [[ -n "$body" ]] && args+=(-H 'Content-Type: application/json' --data-binary "$body")
  for header in "$@"; do args+=(-H "$header"); done
  # Falha de conexão vira HTTP 000: entra como verificação falha, sem abortar o script.
  STATUS="$(curl "${args[@]}" || echo 000)"
  [[ -f "$WORK_DIR/body" ]] || : >"$WORK_DIR/body"
  BODY="$(cat "$WORK_DIR/body")"
}

expect_status() {
  if [[ "$STATUS" == "$1" ]]; then pass "HTTP $1${2:+ — $2}"; else fail "esperado HTTP $1${2:+ — $2}"; fi
}

# expect_json 'expressão jq' 'descrição' → a expressão deve resultar em true
expect_json() {
  if jq -e "$1" >/dev/null 2>&1 <<<"$BODY"; then pass "$2"; else fail "$2 ($1)"; fi
}

expect_error() { # expect_error HTTP ERROR_CODE DISPLAY_TYPE
  expect_status "$1" "$2"
  expect_json ".errorCode == \"$2\" and .displayType == \"$3\"" "errorCode $2 ($3)"
  expect_json '.frontendError | (.code | test("^P-\\d{4}$")) and (.title | length > 0)
    and (.description | length > 0) and (.primaryButton.label | length > 0)
    and (.primaryButton.url | length > 0)' "frontendError completo"
}

pre_checkout() { # pre_checkout slug... → CART_ID
  local products
  products="$(printf '%s\n' "$@" | jq -R '{slug: .}' | jq -sc '{products: .}')"
  request POST /operations/pre-checkout "$products"
  CART_ID="$(jq -r '.cartId // empty' <<<"$BODY")"
}

card_body() { # card_body CART_ID MÉTODO NÚMERO
  jq -nc --arg cart "$1" --arg method "$2" --arg number "$3" \
    '{cartId: $cart, paymentMethod: {name: $method,
      card: {holderName: "Ana Souza", number: $number, expiry: "12/30", cvv: "123"}}}'
}

pix_body() { jq -nc --arg cart "$1" '{cartId: $cart, paymentMethod: {name: "Pix"}}'; }

# poll CART_ID → consulta o status até sair de PROCESSANDO
poll() {
  local attempt
  for ((attempt = 1; attempt <= POLL_MAX_ATTEMPTS; attempt++)); do
    request GET "/operations/checkout/$1"
    if [[ "$STATUS" != "200" ]] || [[ "$(jq -r '.status // empty' <<<"$BODY")" != "PROCESSANDO" ]]; then
      pass "resultado após $attempt consulta(s)"
      return 0
    fi
    sleep "$POLL_INTERVAL"
  done
  fail "pagamento ainda PROCESSANDO após $POLL_MAX_ATTEMPTS consultas"
}

wait_until_ready() {
  printf 'Aguardando %s/actuator/health/readiness ' "$BASE_URL"
  local deadline=$((SECONDS + READY_TIMEOUT))
  until curl -fsS "$BASE_URL/actuator/health/readiness" 2>/dev/null | jq -e '.status == "UP"' >/dev/null 2>&1; do
    if ((SECONDS >= deadline)); then echo; echo "${RED}API não ficou pronta em ${READY_TIMEOUT}s.${RESET}" >&2; exit 1; fi
    printf '.'; sleep 2
  done
  echo " pronta."
}

# ------------------------------------------------------------------------------------------------
wait_until_ready
START=$SECONDS

scenario "Sucesso com cartão de crédito (4242424242424242)"
pre_checkout premium
expect_status 201 "pré-checkout"
expect_json '.cartId and (.products | length == 1) and .products[0].slug == "premium"
  and .products[0].price == 39.90 and .products[0].currency == "BRL"' "carrinho com o Premium"
expect_json '[.paymentMethods[].name] == ["Cartão de Crédito", "Cartão de Débito", "Pix"]' \
  "três meios de pagamento"
request POST /operations/checkout "$(card_body "$CART_ID" "$CREDIT" "$APPROVED_CARD")"
expect_status 202 "checkout aceito"
expect_json ".cartId == \"$CART_ID\" and .status == \"PROCESSANDO\"" "PROCESSANDO"
poll "$CART_ID"
expect_status 200 "aprovado"
expect_json '.status == "APROVADO" and .payment.method == "Cartão de Crédito"
  and .payment.lastDigits == "4242" and .payment.amount == 39.90 and .payment.currency == "BRL"
  and (.payment | has("pixCode") | not) and (.paidAt | test("Z$"))
  and .products == [{slug: "premium", name: "Premium", price: 39.90}]' "contrato de sucesso (cartão)"

scenario "Sucesso com Pix (Básico + Família)"
pre_checkout basico familia
expect_status 201 "pré-checkout"
request POST /operations/checkout "$(pix_body "$CART_ID")"
expect_status 202 "checkout aceito"
poll "$CART_ID"
expect_status 200 "aprovado"
expect_json '.status == "APROVADO" and .payment.method == "Pix" and .payment.amount == 79.80
  and (.payment.pixCode | startswith("000201")) and (.payment | has("lastDigits") | not)' \
  "contrato de sucesso (Pix, com pixCode)"

scenario "Recusa de cartão com final 0002 e nova tentativa no mesmo carrinho"
pre_checkout premium
request POST /operations/checkout "$(card_body "$CART_ID" "$DEBIT" "$DECLINED_CARD")"
expect_status 202 "checkout aceito"
poll "$CART_ID"
expect_error 422 PAYMENT_DECLINED BLOCK
expect_json ".cartId == \"$CART_ID\" and .frontendError.primaryButton.url == \"RETRY\"
  and .frontendError.secondaryButton.url == \"/checkout/pagamento\"" "botões Tentar novamente / Trocar meio"
request POST /operations/checkout "$(pix_body "$CART_ID")"
expect_status 202 "nova tentativa com Pix aceita"
poll "$CART_ID"
expect_json '.status == "APROVADO" and .payment.method == "Pix"' "nova tentativa aprovada"

scenario "Recusa de Pix (header X-Payment-Simulation: DECLINE)"
pre_checkout familia
request POST /operations/checkout "$(pix_body "$CART_ID")" "X-Payment-Simulation: DECLINE"
expect_status 202 "checkout aceito"
poll "$CART_ID"
expect_error 422 PAYMENT_DECLINED BLOCK

scenario "Cartão do exemplo do desafio (4111111111114242) é barrado pelo Luhn"
pre_checkout premium
request POST /operations/checkout "$(card_body "$CART_ID" "$CREDIT" "$CHALLENGE_CARD")"
expect_error 422 INVALID_CARD_DATA INTERVENTION

scenario "Carrinho inexistente"
UNKNOWN_CART="00000000-0000-4000-8000-000000000000"
request POST /operations/checkout "$(pix_body "$UNKNOWN_CART")"
expect_error 404 CART_NOT_FOUND BLOCK
request GET "/operations/checkout/$UNKNOWN_CART"
expect_error 404 CART_NOT_FOUND BLOCK

scenario "Slug inválido"
pre_checkout premium ouro
expect_error 422 PRODUCT_NOT_FOUND BLOCK

scenario "Pagamento duplicado (5 cliques simultâneos em pagar)"
pre_checkout premium
DUPLICATE_BODY="$(card_body "$CART_ID" "$CREDIT" "$APPROVED_CARD")"
for i in 1 2 3 4 5; do
  curl -sS -o "$WORK_DIR/dup-$i" -w '%{http_code}' -X POST "$BASE_URL/operations/checkout" \
    -H 'Content-Type: application/json' --data-binary "$DUPLICATE_BODY" >"$WORK_DIR/dup-$i.status" &
done
wait
ACCEPTED=0; CONFLICTS=0
for i in 1 2 3 4 5; do
  code="$(cat "$WORK_DIR/dup-$i.status")"
  if [[ "$code" == "202" ]]; then ACCEPTED=$((ACCEPTED + 1))
  # Em host lento, um clique tardio pode chegar depois da aprovação: CART_ALREADY_PAID também
  # prova que não houve segunda cobrança.
  elif [[ "$code" == "409" ]] && jq -e '.errorCode | IN("PAYMENT_IN_PROGRESS", "CART_ALREADY_PAID")' \
    "$WORK_DIR/dup-$i" >/dev/null; then
    CONFLICTS=$((CONFLICTS + 1)); fi
done
STATUS="202×$ACCEPTED 409×$CONFLICTS"; BODY="(5 requisições simultâneas)"
if ((ACCEPTED == 1 && CONFLICTS == 4)); then pass "exatamente 1 × 202 e 4 × 409 (PAYMENT_IN_PROGRESS)"
else fail "esperado 1 × 202 e 4 × 409 PAYMENT_IN_PROGRESS"; fi
poll "$CART_ID"
expect_json '.status == "APROVADO"' "uma única cobrança aprovada"
request POST /operations/checkout "$DUPLICATE_BODY"
expect_error 409 CART_ALREADY_PAID BLOCK

# ------------------------------------------------------------------------------------------------
printf '\n%d verificações em %ds — ' "$CHECKS" "$((SECONDS - START))"
if ((FAILURES > 0)); then
  printf '%s%d falha(s).%s\n' "$RED" "$FAILURES" "$RESET"
  exit 1
fi
printf '%stodas OK.%s\n' "$GREEN" "$RESET"
