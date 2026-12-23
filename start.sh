#!/bin/sh
# Starts Job Agent on macOS or Linux. The first run downloads what it needs, so it takes a few minutes.
cd "$(dirname "$0")" || exit 1
version=$(java -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)
if [ "${version:-0}" -lt 21 ]; then
  echo "Java 21 or newer is needed. Install it from https://adoptium.net and run this again."
  exit 1
fi
if [ -z "$ANTHROPIC_API_KEY" ] && [ ! -f .env ]; then
  printf 'Paste your Claude API key (from https://platform.claude.com), then press Enter: '
  stty -echo 2>/dev/null; read -r key; stty echo 2>/dev/null; echo
  [ -n "$key" ] || { echo "No key entered."; exit 1; }
  (umask 077; printf 'ANTHROPIC_API_KEY=%s\n' "$key" > .env)
  echo "Saved in .env on this computer. Git ignores that file."
fi
echo "Starting. When you see 'Started JobAgentApplication', open http://localhost:8080"
exec sh ./mvnw -q spring-boot:run
