#!/bin/bash
# Saves small files (signing keys, configs) to Bitwarden as secure notes, one note per file.
# Each note holds the file as base64, its SHA-256, any extra text you give, and a restore command.
# Secure notes need no Bitwarden Premium (attachments do). Notes cap at 10,000 characters,
# so keep files under about 7 KB.
#
# Usage:  save-to-bitwarden.sh "Note name" path/to/file ["extra text, e.g. passwords/alias"] [-- "Name 2" file2 ["extra"] ...]
# Example, from the repo root (the app signing keys; see "Signing keys" in the README):
#   scripts/save-to-bitwarden.sh "Dumbphone signing key: Maps" maps/debug.keystore "Store password: android  Key alias: maps  Key password: android" \
#     -- "Dumbphone signing key: Bridge" bridge/debug.keystore "Store password: android  Key alias: bridge  Key password: android" \
#     -- "Dumbphone signing key: Reminders" reminders/debug.keystore "Store password: android  Key alias: reminders  Key password: android"
#
# bw login/unlock prompt for a password, so run this in a real terminal (not a non-interactive shell).
set -euo pipefail
command -v bw >/dev/null || { echo "install the CLI: brew install bitwarden-cli" >&2; exit 1; }
command -v jq >/dev/null || { echo "needs jq" >&2; exit 1; }
[ $# -ge 2 ] || { sed -n '2,13p' "$0"; exit 1; }

if ! bw login --check >/dev/null 2>&1; then bw login; fi
export BW_SESSION="$(bw unlock --raw)"
trap 'bw lock >/dev/null 2>&1 || true' EXIT
bw sync >/dev/null

save() { # name file [extra]
  local name=$1 file=$2 extra=${3:-}
  [ -f "$file" ] || { echo "missing: $file" >&2; return 1; }
  if bw list items --search "$name" | jq -e --arg n "$name" 'map(select(.name==$n)) | length > 0' >/dev/null; then
    echo "skip: \"$name\" already exists"; return
  fi
  local base sha notes
  base=$(basename "$file"); sha=$(shasum -a 256 "$file" | cut -d' ' -f1)
  notes=$(printf 'File: %s (saved from %s on %s)\n%s\nSHA-256: %s\n\nRestore: copy only the base64 block below, then\n  pbpaste | base64 -d > %s && shasum -a 256 %s\n\n%s\n' \
    "$base" "$file" "$(date +%Y-%m-%d)" "$extra" "$sha" "$base" "$base" "$(base64 -i "$file")")
  [ ${#notes} -le 10000 ] || { echo "too big for a note: $file" >&2; return 1; }
  bw get template item | jq --arg n "$name" --arg notes "$notes" \
    '.type=2 | .secureNote={type:0} | .name=$n | .notes=$notes | .login=null | .fields=[]' \
    | bw encode | bw create item >/dev/null
  echo "saved: \"$name\""
}

args=()
for a in "$@" --; do
  if [ "$a" = -- ]; then [ ${#args[@]} -gt 0 ] && save "${args[@]}"; args=(); else args+=("$a"); fi
done
