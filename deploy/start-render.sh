#!/usr/bin/env bash
set -eu

# Fit both processes into the Render Free instance's 512 MB.
java -Xms32m -Xmx144m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -jar /app/backend.jar &
backend_pid=$!
node --max-old-space-size=112 /app/web/server.js &
frontend_pid=$!

status=0
wait -n "$backend_pid" "$frontend_pid" || status=$?
exit "$status"
