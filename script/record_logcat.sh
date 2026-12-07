#!/bin/bash
# Usage: record_logcat.sh <file>
# Clears the device log and records it to <file> in the background until the device goes away.
# Never fails, so a missing log cannot fail the tests it would have explained.
LOGCAT="${1:-logcat.txt}"

adb logcat -c || echo "record_logcat.sh: could not clear the log, recording it as is"
# nohup and no inherited stdio: the emulator runner runs each script line as its own shell and waits for its output
# to close, and the recorder has to outlive this line.
nohup adb logcat -v threadtime > "$LOGCAT" 2>&1 < /dev/null &
echo "record_logcat.sh: recording logcat to $LOGCAT (pid $!)"
exit 0
