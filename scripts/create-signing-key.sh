#!/usr/bin/env bash
# Creates the release signing key for Call Sync (run once, on your own computer).
# Needs Java's "keytool" (comes with Java or Android Studio).
#
#   ./scripts/create-signing-key.sh            -> callsync-release.jks + callsync-release.jks.base64.txt
#
# Keep callsync-release.jks and its password safe (e.g. in a password manager). If you lose them,
# phones can't install updates without uninstalling the app first.
set -euo pipefail

OUT="${1:-callsync-release.jks}"
ALIAS="callsync"

if [ -e "$OUT" ]; then
  echo "$OUT already exists; not overwriting it." >&2
  exit 1
fi
if ! command -v keytool >/dev/null; then
  echo "keytool not found. Install Java (or Android Studio) first." >&2
  exit 1
fi

read -r -s -p "Choose a password for the key (at least 6 characters): " PW; echo
read -r -s -p "Type it again: " PW2; echo
if [ "$PW" != "$PW2" ] || [ "${#PW}" -lt 6 ]; then
  echo "Passwords don't match or are shorter than 6 characters." >&2
  exit 1
fi

keytool -genkeypair -keystore "$OUT" -storetype PKCS12 -alias "$ALIAS" \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -storepass "$PW" -keypass "$PW" -dname "CN=Call Sync" >/dev/null

base64 < "$OUT" | tr -d '\n' > "$OUT.base64.txt"

cat <<MSG

Created $OUT (alias "$ALIAS").

Now add two secrets on GitHub: repository → Settings → Secrets and variables → Actions → New repository secret
  KEYSTORE_BASE64    = the whole contents of $OUT.base64.txt
  KEYSTORE_PASSWORD  = the password you just chose

Then delete $OUT.base64.txt and keep $OUT and the password somewhere safe.
MSG
