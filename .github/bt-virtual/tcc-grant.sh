#!/bin/zsh
# Grant kTCCServiceBluetoothAlways to each binary path given, in both the
# system and the current user's TCC.db, pinned to the binary's designated
# requirement (cdhash for ad-hoc code). Needs root and SIP off.
set -e
for bin in "$@"; do
  req=$(codesign -d -r- "$bin" 2>&1 | sed -n 's/^designated => //p')
  if [ -z "$req" ]; then
    cd=$(codesign -dvvv "$bin" 2>&1 | sed -n 's/^CDHash=//p')
    req="cdhash H\"$cd\""
  fi
  tmp=$(mktemp); echo "$req" | csreq -r- -b "$tmp"; hex=$(xxd -p "$tmp" | tr -d '\n'); rm -f "$tmp"
  sql="insert or replace into access (service,client,client_type,auth_value,auth_reason,auth_version,csreq,flags) values ('kTCCServiceBluetoothAlways','$bin',1,2,4,1,X'$hex',0)"
  # System DB grant (keyed to the cdhash; this is what the disclaimed probe relies on).
  sudo sqlite3 "/Library/Application Support/com.apple.TCC/TCC.db" "$sql"
  echo "granted (system) $bin ($req)"
  # Per-user DB grant, best effort: on a fresh image (e.g. the macOS 27 runner) the user
  # TCC.db and its directory may not exist. Create the dir and tolerate a write that still
  # fails, rather than aborting the job -- the system grant above covers the headless probe.
  user_dir="$HOME/Library/Application Support/com.apple.TCC"
  mkdir -p "$user_dir" 2>/dev/null || true
  if sudo sqlite3 "$user_dir/TCC.db" "$sql" 2>/dev/null; then
    echo "granted (user) $bin"
  else
    echo "skipped user TCC.db grant (not writable); relying on the system grant"
  fi
done
