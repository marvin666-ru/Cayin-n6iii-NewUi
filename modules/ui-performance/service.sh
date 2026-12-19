#!/system/bin/sh
MODDIR=${0%/*}
. "$MODDIR/controls.sh"
supported_device || exit 0

umask 077
STATE="$MODDIR/original_state"
LOG="$MODDIR/apply.log"
WORKER="$MODDIR/.worker"
exec 9>"$MODDIR/.runtime.lock" || exit 1
flock -n 9 || exit 0
read_value /proc/sys/kernel/random/boot_id BOOT_ID && [ -n "$BOOT_ID" ] || exit 1

active() {
    [ -d "$MODDIR" ] && [ ! -e "$MODDIR/stop" ] &&
        [ ! -e "$MODDIR/disable" ] && [ ! -e "$MODDIR/remove" ]
}

stop_listener() {
    if [ -n "$listener" ]; then
        kill "$listener" 2>/dev/null || :
        wait "$listener" 2>/dev/null || :
        listener=
    fi
}

cleanup() {
    stop_listener
    [ -z "$event_pipe" ] || rm -f "$event_pipe"
    rm -f "$WORKER"
}

trap cleanup EXIT
trap 'exit 0' HUP INT TERM
printf '%s\n' "$$" > "$WORKER" || exit 1

attempt=0
while active && [ "$attempt" -lt 65 ]; do
    if [ "$(getprop sys.boot_completed)" = 1 ] && controls_ready; then break; fi
    sleep 1
    attempt=$((attempt + 1))
done
active || exit 0
if [ "$attempt" -eq 65 ]; then
    printf '%s\n' 'error=controls_not_ready' > "$LOG"
    exit 1
fi

if ! load_state; then
    read_value "$CPU0" OLD_CPU0 && [ -n "$OLD_CPU0" ] &&
        read_value "$CPU4" OLD_CPU4 && [ -n "$OLD_CPU4" ] &&
        read_value "$GPU/min_freq" OLD_GPU && is_uint "$OLD_GPU" || exit 1
    pending="$STATE.$$"
    if ! { printf '%s\n' "$OLD_CPU0" "$OLD_CPU4" "$OLD_GPU" "$BOOT_ID" > "$pending" &&
            mv -f "$pending" "$STATE"; }; then
        rm -f "$pending"
        exit 1
    fi
fi

record_status() {
    if [ "$1" != "$LAST_STATUS" ]; then
        printf '%s\n' "$1" > "$LOG" && LAST_STATUS=$1
    fi
}

apply_profile() {
    active || return 0
    case "$1" in
        0) screen=on; target=$GPU_ON; governor=$CPU_ON ;;
        4) screen=off; target=$GPU_OFF; governor=$CPU_OFF ;;
        *) return 0 ;;
    esac
    cpu_error=
    set_governor "$CPU0" "$governor" || cpu_error='error=cpu_governor_apply_failed '
    set_governor "$CPU4" "$governor" || cpu_error='error=cpu_governor_apply_failed '
    read_value "$GPU/max_freq" MAXIMUM && is_uint "$MAXIMUM" || return 0
    read_value "$GPU/min_freq" CURRENT || return 0
    if [ "$MAXIMUM" -ge "$target" ] && [ "$CURRENT" != "$target" ]; then
        if ! write_checked "$GPU/min_freq" "$target"; then
            record_status "screen=$screen error=gpu_floor_apply_failed gpu_min=$READBACK gpu_max=$MAXIMUM"
            return 0
        fi
        CURRENT=$READBACK
    fi
    read_value "$CPU0" GOVERNOR0 && read_value "$CPU4" GOVERNOR4 || return 0
    record_status "screen=$screen ${cpu_error}cpu0=$GOVERNOR0 cpu4=$GOVERNOR4 gpu_min=$CURRENT gpu_max=$MAXIMUM"
}

event_target() {
    case "$1" in
        0) expected=4 ;;
        1) expected=0 ;;
        *) return 1 ;;
    esac
}

settle_display() {
    remaining=7
    while [ "$remaining" -gt 0 ] && active; do
        # Read any newer event while the backlight is settling. No work occurs
        # during screen idle; this bounded wait is only used after an event.
        if IFS= read -r -t 0.15 newer <&3; then event_target "$newer" || :; fi
        if read_value "$BACKLIGHT" BL_POWER && [ "$BL_POWER" = "$expected" ]; then break; fi
        remaining=$((remaining - 1))
    done
    # The physical backlight remains authoritative even if an event was stale.
    if read_value "$BACKLIGHT" BL_POWER; then apply_profile "$BL_POWER"; fi
}

event_pipe="$MODDIR/.screen-events"
rm -f "$event_pipe" && mkfifo "$event_pipe" || exit 1
while active; do
    if read_value "$BACKLIGHT" BL_POWER; then apply_profile "$BL_POWER"; fi
    logcat -b events -v raw -T 1 -s screen_toggled:I 9>&- > "$event_pipe" 2>/dev/null &
    listener=$!
    exec 3< "$event_pipe" || exit 1
    while active && IFS= read -r EVENT <&3; do
        if event_target "$EVENT"; then settle_display; fi
    done
    exec 3<&-
    stop_listener
    if active; then sleep 3; fi
done
