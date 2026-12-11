#!/bin/bash
# Grants kTCCServiceBluetoothAlways to each client given: a binary path, pinned to the binary's designated requirement
# (its cdhash for ad-hoc code), or bundle:<id>, an app by its bundle id. Writes the system TCC.db, the user's, and the
# per-user stores macOS 27 keeps in ProtectedSystem containers, then restarts tccd. Needs sudo and SIP off.
#
# A binary granted by path has to run as its own responsible process (disclaim.c), or the grant of whatever started it
# applies instead.
set -euo pipefail

databases=("/Library/Application Support/com.apple.TCC/TCC.db" "$HOME/Library/Application Support/com.apple.TCC/TCC.db")
while IFS= read -r db; do databases+=("$db"); done < <(sudo find /private/var/containers/Data/ProtectedSystem -name TCC.db 2>/dev/null || true)
mkdir -p "$HOME/Library/Application Support/com.apple.TCC" 2>/dev/null || true

for client in "$@"; do
  case "$client" in
    bundle:*)
      name="${client#bundle:}"
      type=0
      csreq=NULL
      ;;
    *)
      name="$client"
      type=1
      req=$(codesign -d -r- "$client" 2>&1 | sed -n 's/^designated => //p')
      if [ -z "$req" ]; then
        req="cdhash H\"$(codesign -dvvv "$client" 2>&1 | sed -n 's/^CDHash=//p')\""
      fi
      tmp=$(mktemp)
      echo "$req" | csreq -r- -b "$tmp"
      csreq="X'$(xxd -p "$tmp" | tr -d '\n')'"
      rm -f "$tmp"
      ;;
  esac
  delete="DELETE FROM access WHERE service='kTCCServiceBluetoothAlways' AND client='$name';"
  short="INSERT INTO access (service,client,client_type,auth_value,auth_reason,auth_version,csreq,flags)
    VALUES ('kTCCServiceBluetoothAlways','$name',$type,2,4,1,$csreq,0);"
  # The schema of macOS 27's stores has columns without defaults.
  full="INSERT INTO access (service,client,client_type,auth_value,auth_reason,auth_version,csreq,policy_id,
    indirect_object_identifier_type,indirect_object_identifier,indirect_object_code_identity,flags,last_modified,pid,
    pid_version,boot_uuid,last_reminded,one_time_reprompt_eligible,reminder_count)
    VALUES ('kTCCServiceBluetoothAlways','$name',$type,2,2,1,$csreq,NULL,NULL,'UNUSED',NULL,0,strftime('%s','now'),NULL,
    NULL,'UNUSED',strftime('%s','now'),0,0);"
  for db in "${databases[@]}"; do
    if sudo sqlite3 "$db" "$delete $short" 2>/dev/null || sudo sqlite3 "$db" "$delete $full" 2>/dev/null; then
      echo "granted Bluetooth to $name in $db"
    else
      echo "could not write $db; skipped"
    fi
  done
done

sudo launchctl kickstart -k system/com.apple.tccd 2>/dev/null || true
sudo launchctl kickstart -k "gui/$(id -u)/com.apple.tccd" 2>/dev/null || true
