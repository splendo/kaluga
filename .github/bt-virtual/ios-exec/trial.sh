#!/bin/bash
# Whether this Mac runs a bare iOS binary as a plain process, spawned with the iOS platform. The binary carries its
# Info.plist and is signed ad hoc with an application identifier, which the app sandbox of an iOS process needs. On a
# Mac booted with amfi_get_out_of_my_way=1 that is enough; otherwise amfid refuses the restricted entitlements of an
# ad-hoc binary and the sandbox set-up traps. amfi-allow (Lakr233/amfi-allow, pinned) tells the running amfid to accept
# this binary's code directory, with SIP off, without the boot argument. This tries the spawn before and after it.
set -uo pipefail
cd "$(dirname "$0")" || exit 1
AMFI_ALLOW_COMMIT=aabe81d621f0824fd3247e13201a0700a9cffb8e
W=$(mktemp -d)
csrutil status; echo "boot-args: $(nvram boot-args 2>&1)"

cc -o "$W/iosspawn" iosspawn.c
xcrun -sdk iphoneos clang -arch arm64 -mios-version-min=15.0 hello.c -o "$W/hello" -Wl,-sectcreate,__TEXT,__info_plist,Info.plist
codesign -f -s - --entitlements ent.plist "$W/hello"
codesign -dvvv "$W/hello" 2>&1 | sed -n 's/^CDHash=/cdhash /p'

reason() {
  local report
  sleep 3
  report=$(find "$HOME/Library/Logs/DiagnosticReports" -name 'hello*.ips' -newermt '-60 seconds' 2>/dev/null | head -1)
  [ -n "$report" ] || { echo "(no crash report)"; return; }
  grep -o -i -E 'Unable to[^"]*|container id[^"]*|EXC_[A-Z_]*|Trace/BPT[^"]*|"termination"[^}]*' "$report" | head -8
}

echo "== before amfi-allow"
"$W/iosspawn" "$W/hello"; echo "RESULT before: exit $?"
reason

echo "== build amfi-allow @ $AMFI_ALLOW_COMMIT"
git clone -q https://github.com/Lakr233/amfi-allow "$W/amfi-allow"
git -C "$W/amfi-allow" checkout -q "$AMFI_ALLOW_COMMIT"
make -C "$W/amfi-allow" >/dev/null && echo "built"

echo "== amfi-allow allow"
sudo "$W/amfi-allow/amfi-allow" allow "$W/hello"
sudo "$W/amfi-allow/amfi-allow" status

echo "== after amfi-allow"
"$W/iosspawn" "$W/hello"; echo "RESULT after: exit $?"
reason

sudo "$W/amfi-allow/amfi-allow" off 2>/dev/null || true
