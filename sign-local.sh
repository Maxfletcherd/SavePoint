#!/usr/bin/env bash
# macOS. Key remains outside this checkout. Never echo the password.
set -euo pipefail
umask 077
export SAVEPOINT_KEY="${SAVEPOINT_KEY:-$PWD/../SavePoint-signing/release.p12}"
service=uk.savepoint.local.release
if [[ "${1:-}" = --init ]]; then
  [[ ! -e "$SAVEPOINT_KEY" ]] || { echo "Already provisioned"; exit 1; }
  mkdir -p "$(dirname "$SAVEPOINT_KEY")"
  if security find-generic-password -a SavePoint -s "$service" >/dev/null 2>&1; then
    echo 'Existing Keychain entry. Locate the original keystore first.'; exit 1
  fi
  export SIGN_PASS="$(openssl rand -hex 32)"
  printf 'add-generic-password -a SavePoint -s %s -w %s\n' "$service" "$SIGN_PASS" | security -i >/dev/null 2>&1
  [[ "$(security find-generic-password -a SavePoint -s "$service" -w)" = "$SIGN_PASS" ]]
  keytool -genkeypair -keystore "$SAVEPOINT_KEY" -storepass:env SIGN_PASS -alias savepoint -keyalg RSA -keysize 3072 -validity 15000 -dname CN=SavePoint
  exit
fi
test -f "$SAVEPOINT_KEY"
SIGN_PASS="$(security find-generic-password -a SavePoint -s "$service" -w)"
export SIGN_PASS
bash build.sh
