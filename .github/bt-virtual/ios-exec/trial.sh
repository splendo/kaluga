#!/bin/bash
# Whether this Mac runs a bare iOS binary as a plain process: spawned with the iOS platform, signed ad hoc with an
# application identifier, and carrying its Info.plist, which the app sandbox of an iOS process needs.
set -uo pipefail
cd "$(dirname "$0")" || exit 1
W=$(mktemp -d)
csrutil status; echo "boot-args: $(nvram boot-args 2>&1)"
cc -o "$W/iosspawn" iosspawn.c
xcrun -sdk iphoneos clang -arch arm64 -mios-version-min=15.0 hello.c -o "$W/hello" -Wl,-sectcreate,__TEXT,__info_plist,Info.plist
codesign -f -s - --entitlements ent.plist "$W/hello"
"$W/hello"; echo "RESULT direct: exit $?"
"$W/iosspawn" "$W/hello"; echo "RESULT iOS platform: exit $?"
