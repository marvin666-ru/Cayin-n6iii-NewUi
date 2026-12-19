#!/system/bin/sh
MODDIR=${0%/*}
. "$MODDIR/controls.sh"
supported_device || exit 0

STATE="$MODDIR/original_state"
[ -d "$MODDIR" ] && : > "$MODDIR/stop"
if read_value "$MODDIR/.worker" WORKER_PID && is_uint "$WORKER_PID" && [ "$WORKER_PID" -gt 1 ] &&
        [ -r "/proc/$WORKER_PID/cmdline" ] &&
        tr '\000' '\n' < "/proc/$WORKER_PID/cmdline" | grep -Fxq -- "$MODDIR/service.sh"; then
    kill -TERM "$WORKER_PID" 2>/dev/null || :
fi

# Do not restore while the worker could still write to sysfs.
exec 9>"$MODDIR/.runtime.lock" || exit 1
attempt=0
until flock -n 9; do
    [ "$attempt" -lt 40 ] || exit 1
    sleep 0.1
    attempt=$((attempt + 1))
done
read_value /proc/sys/kernel/random/boot_id BOOT_ID && [ -n "$BOOT_ID" ] || exit 1
restore_state
