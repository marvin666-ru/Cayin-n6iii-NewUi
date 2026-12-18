#!/system/bin/sh
MODDIR=${0%/*}
CPU0=/sys/devices/system/cpu/cpufreq/policy0/scaling_governor
CPU4=/sys/devices/system/cpu/cpufreq/policy4/scaling_governor
GPU=/sys/class/kgsl/kgsl-3d0/devfreq
BACKLIGHT=/sys/class/backlight/panel0-backlight/bl_power
GPU_ON=600000000
GPU_OFF=320000000
LOG="$MODDIR/apply.log"

[ "$(getprop ro.product.model)" = N6iii ] || exit 0

count=0
while [ "$(getprop sys.boot_completed)" != 1 ] && [ "$count" -lt 60 ]; do
    sleep 1
    count=$((count + 1))
done
[ "$(getprop sys.boot_completed)" = 1 ] || exit 1
sleep 5

[ -f "$CPU0" ] && [ -f "$CPU4" ] && [ -f "$GPU/min_freq" ] && [ -r "$BACKLIGHT" ] || exit 1
grep -qw "$GPU_ON" "$GPU/available_frequencies" || exit 1
grep -qw "$GPU_OFF" "$GPU/available_frequencies" || exit 1

OLD_CPU0=$(cat "$CPU0")
OLD_CPU4=$(cat "$CPU4")
OLD_GPU=$(cat "$GPU/min_freq")
GPU_MAX=$(cat "$GPU/max_freq")

case "$OLD_GPU:$GPU_MAX" in
    *[!0-9:]*|:*|*:) exit 1 ;;
esac
[ "$GPU_MAX" -ge "$GPU_ON" ] || exit 1

if [ ! -f "$MODDIR/original_state" ]; then
    printf '%s\n%s\n%s\n' "$OLD_CPU0" "$OLD_CPU4" "$OLD_GPU" > "$MODDIR/original_state"
fi

[ "$OLD_CPU0" = performance ] || echo performance > "$CPU0"
[ "$OLD_CPU4" = performance ] || echo performance > "$CPU4"

apply_gpu() {
    case "$(cat "$BACKLIGHT" 2>/dev/null)" in
        0) SCREEN=on; TARGET="$GPU_ON" ;;
        4) SCREEN=off; TARGET="$GPU_OFF" ;;
        *) return ;;
    esac

    CURRENT_MAX=$(cat "$GPU/max_freq" 2>/dev/null) || return
    case "$CURRENT_MAX" in *[!0-9]*|'') return ;; esac
    [ "$CURRENT_MAX" -ge "$TARGET" ] || return

    CURRENT=$(cat "$GPU/min_freq" 2>/dev/null) || return
    if [ "$CURRENT" != "$TARGET" ]; then
        # KGSL may report EINVAL after applying a valid floor. Trust readback.
        printf '%s\n' "$TARGET" > "$GPU/min_freq" 2>/dev/null
        [ "$(cat "$GPU/min_freq" 2>/dev/null)" = "$TARGET" ] || return
    fi
    printf 'screen=%s cpu0=%s cpu4=%s gpu_min=%s gpu_max=%s\n' \
        "$SCREEN" "$(cat "$CPU0")" "$(cat "$CPU4")" \
        "$(cat "$GPU/min_freq")" "$CURRENT_MAX" > "$LOG"
}

apply_gpu

# screen_toggled is emitted on both transitions. Verify the backlight after
# the display has settled, since the event can arrive before bl_power changes.
while [ -d "$MODDIR" ] && [ ! -e "$MODDIR/stop" ] && \
      [ ! -e "$MODDIR/disable" ] && [ ! -e "$MODDIR/remove" ]; do
    logcat -b events -v raw -T 1 -s screen_toggled:I 2>/dev/null |
        while IFS= read -r EVENT; do
            case "$EVENT" in
                0|1)
                    [ -e "$MODDIR/stop" ] && break
                    sleep 1
                    [ -e "$MODDIR/stop" ] && break
                    apply_gpu
                    ;;
            esac
        done
    sleep 3
done
