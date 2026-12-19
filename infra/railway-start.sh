#!/bin/bash
set -eu
# One pilot replica. Redis holds only transient matching data.
test "$SPRING_PROFILES_ACTIVE" = production
test "$PORT" = 8081
nginx -t
redis-server --bind 127.0.0.1 --save '' --appendonly no --maxmemory 32mb --maxmemory-policy noeviction &
cache=$!
java -jar app.jar &
api=$!
nginx -g 'daemon off;' &
web=$!
stop() {
  kill -TERM "$web" "$api" "$cache" 2>/dev/null || true
  wait || true
}
trap stop EXIT
trap 'exit 0' TERM INT
wait -n || true
exit 1
