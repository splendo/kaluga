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
  for db in "/Library/Application Support/com.apple.TCC/TCC.db" "$HOME/Library/Application Support/com.apple.TCC/TCC.db"; do
    sudo sqlite3 "$db" "insert or replace into access (service,client,client_type,auth_value,auth_reason,auth_version,csreq,flags) values ('kTCCServiceBluetoothAlways','$bin',1,2,4,1,X'$hex',0)"
  done
  echo "granted $bin ($req)"
done
