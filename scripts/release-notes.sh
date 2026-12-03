#!/usr/bin/env bash
# Prints the CHANGELOG.md section for a version (e.g. 1.2.0), without its heading.
# Used by the release workflow; exits 1 if the section is missing or empty.
set -euo pipefail
version="${1:?usage: release-notes.sh <version>}"
file="${2:-CHANGELOG.md}"
notes="$(awk -v v="$version" '
  /^## / { if (found) exit; h=$2; gsub(/[\[\]v]/, "", h); if (h == v) { found=1; next } }
  found { print }
' "$file")"
# Trim blank lines at the start and end.
notes="$(printf '%s\n' "$notes" | sed -e '/./,$!d' | sed -e ':a' -e '/^\n*$/{$d;N;ba' -e '}')"
if [ -z "$notes" ]; then
  exit 1
fi
printf '%s\n' "$notes"
