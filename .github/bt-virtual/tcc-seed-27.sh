#!/bin/sh
# Seed kTCCServiceBluetoothAlways for the probe into the macOS 27 per-user TCC
# store. On 27 that store is not under $HOME but in a ProtectedSystem container,
# and tccd keys a bare Mach-O by its code-signing identifier (client_type=0),
# not by path. The grant is pinned with a csreq compiled from the live binary,
# then a fresh tccd is kicked so it reads the on-disk grant (as on a cold boot).
# Run as the runner user (not under sudo), so the tccd target uid is the user's.
set -eu

bin="$1"

rdb=$(sudo find /private/var/containers/Data/ProtectedSystem -name TCC.db 2>/dev/null | head -1)
if [ -z "$rdb" ]; then
  echo "::error::no ProtectedSystem TCC.db found" >&2
  exit 1
fi
echo "per-user TCC.db: $rdb"

client=$(codesign -dvvv "$bin" 2>&1 | sed -n 's/^Identifier=//p')
if [ -z "$client" ]; then
  echo "::error::could not read code-signing identifier from $bin" >&2
  exit 1
fi

req=$(codesign -d -r- "$bin" 2>&1 | sed -n 's/^designated => //p')
if [ -z "$req" ]; then
  cd=$(codesign -dvvv "$bin" 2>&1 | sed -n 's/^CDHash=//p')
  req="cdhash H\"$cd\""
fi
tmp=$(mktemp)
echo "$req" | csreq -r- -b "$tmp"
hex=$(xxd -p "$tmp" | tr -d '\n')
rm -f "$tmp"
echo "client=$client req=$req"

sudo sqlite3 "$rdb" <<SQL
DELETE FROM access WHERE service='kTCCServiceBluetoothAlways' AND client='$client';
INSERT INTO access (service,client,client_type,auth_value,auth_reason,auth_version,csreq,policy_id,indirect_object_identifier_type,indirect_object_identifier,indirect_object_code_identity,flags,last_modified,pid,pid_version,boot_uuid,last_reminded,one_time_reprompt_eligible,reminder_count) VALUES('kTCCServiceBluetoothAlways','$client',0,2,2,1,X'$hex',NULL,NULL,'UNUSED',NULL,0,strftime('%s','now'),NULL,NULL,'UNUSED',strftime('%s','now'),0,0);
SQL

echo "=== probe row ==="
sudo sqlite3 "$rdb" "select service,client,client_type,auth_value,auth_reason,length(csreq) from access where client='$client';"

uid=$(id -u)
sudo launchctl kickstart -k "gui/$uid/com.apple.tccd"
echo "kickstarted gui/$uid/com.apple.tccd"
