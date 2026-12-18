#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p target
apiJar="$PWD/payment-service/target/payment-service-0.1.0.jar"
pspJar="$PWD/mock-psp/target/mock-psp-0.1.0.jar"

if [[ -s target/api.pid ]]; then
  pid=$(cat target/api.pid)
  if [[ "$pid" =~ ^[0-9]+$ ]] && ps -p "$pid" -o command= | grep -Fq -- "-jar $apiJar"; then
    if [[ ${1:-} == stop ]]; then
      kill "$pid"
      echo 'Stopping both Java applications.'
    else
      echo 'Already running. Open http://127.0.0.1:8081/ or use ./run.sh stop to rebuild.'
    fi
    exit 0
  fi
fi
if [[ ${1:-} == stop ]]; then echo 'No running lab found.'; exit 0; fi

docker compose up -d --wait db
echo 'Building both services and running PostgreSQL tests…'
mvn -B -ntp package >target/build.log 2>&1 || { tail -60 target/build.log; exit 1; }
export WEBHOOK_SECRET="${WEBHOOK_SECRET:-$(openssl rand -hex 32)}"
java -jar "$pspJar" >target/psp.log 2>&1 &
psp=$!
java -jar "$apiJar" >target/payment.log 2>&1 &
api=$!
echo "$api" >target/api.pid
trap 'kill "$api" "$psp" 2>/dev/null || true; rm -f target/api.pid' EXIT
trap 'exit 130' INT TERM
for attempt in {1..60}; do
  if ! kill -0 "$api" 2>/dev/null || ! kill -0 "$psp" 2>/dev/null; then
    tail -60 target/{payment,psp}.log
    exit 1
  fi
  if curl -fsS http://127.0.0.1:8081/ >/dev/null 2>&1 && curl -fsS http://127.0.0.1:9090/lab.css >/dev/null 2>&1; then
    echo 'Open http://127.0.0.1:8081/ — Ctrl+C stops both Java apps. PostgreSQL stays up.'
    wait "$api" || true
    exit 0
  fi
  sleep 1
done
echo 'Startup timed out. Check target/payment.log and target/psp.log.'
exit 1
