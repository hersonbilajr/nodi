#!/usr/bin/env bash
# Only on an isolated CI runner. Never re-use the local project or live credentials.
set -euo pipefail
test "${GITHUB_ACTIONS:-}" = true
test ! -e .env
python3 infra/setup_env.py
export COMPOSE_PROJECT_NAME=nodi_ci
export JWT_SECRET=$(openssl rand -base64 32)
export POSTGRES_PASSWORD=$(openssl rand -hex 32)
export TLS_DIR=$(mktemp -d)
export DOCUMENT_SECRET=$(openssl rand -base64 32)
export TWILIO_ACCOUNT_SID="AC$(openssl rand -hex 16)"
export TWILIO_AUTH_TOKEN=$(openssl rand -hex 16)
export TWILIO_FROM=+258840000000
# Use a separate disposable database for the HTTPS smoke test.
local_stack=(docker compose -p nodi_ci -f compose.yaml -f infra/compose.ci.yaml)
secure=(docker compose -p nodi_tls -f compose.yaml -f compose.production.yaml -f infra/compose.ci.yaml)
wait_for_api() {
    for i in $(seq 1 90); do
        if curl -fs --max-time 3 "$@" | grep -q '"UP"'; then return; fi
        sleep 2
    done
    return 1
}
"${local_stack[@]}" up --build -d
wait_for_api http://127.0.0.1:8080/actuator/health
curl -fs http://127.0.0.1:8080/ | grep -q NODI
"${local_stack[@]}" exec -T db psql -U nodi -d nodi -v ON_ERROR_STOP=1 < infra/demo-drivers.sql
python3 infra/demo-admin.py
# Keep both batches inside the gateway OTP rate limit.
sleep 13
python3 infra/load.py
python3 infra/recovery.py drill backups/ci.dump --project nodi_ci
"${local_stack[@]}" logs --no-color backend gateway | python3 infra/log_check.py
"${local_stack[@]}" down
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=localhost -addext subjectAltName=DNS:localhost \
    -keyout "$TLS_DIR/privkey.pem" -out "$TLS_DIR/fullchain.pem" 2>/dev/null
"${secure[@]}" up -d --build
wait_for_api --cacert "$TLS_DIR/fullchain.pem" https://localhost/actuator/health
status=$(curl --cacert "$TLS_DIR/fullchain.pem" -sS -o /dev/null -w '%{http_code}' https://localhost/actuator/metrics)
test "$status" = 401
"${secure[@]}" logs --no-color backend gateway | python3 infra/log_check.py
"${secure[@]}" down
