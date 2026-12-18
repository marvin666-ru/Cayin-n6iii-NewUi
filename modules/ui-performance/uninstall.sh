#!/system/bin/sh
MODDIR=${0%/*}
STATE="$MODDIR/original_state"
CPU0=/sys/devices/system/cpu/cpufreq/policy0/scaling_governor
CPU4=/sys/devices/system/cpu/cpufreq/policy4/scaling_governor
GPU=/sys/class/kgsl/kgsl-3d0/devfreq

[ -d "$MODDIR" ] && : > "$MODDIR/stop"
[ -f "$STATE" ] || exit 0
OLD_CPU0=$(sed -n '1p' "$STATE")
OLD_CPU4=$(sed -n '2p' "$STATE")
OLD_GPU=$(sed -n '3p' "$STATE")

if [ "$(cat "$CPU0" 2>/dev/null)" = performance ] && grep -qw "$OLD_CPU0" /sys/devices/system/cpu/cpufreq/policy0/scaling_available_governors; then
    echo "$OLD_CPU0" > "$CPU0"
fi
if [ "$(cat "$CPU4" 2>/dev/null)" = performance ] && grep -qw "$OLD_CPU4" /sys/devices/system/cpu/cpufreq/policy4/scaling_available_governors; then
    echo "$OLD_CPU4" > "$CPU4"
fi
case "$(cat "$GPU/min_freq" 2>/dev/null)" in
    320000000|600000000)
        case "$OLD_GPU" in
            *[!0-9]*|'') ;;
            *) grep -qw "$OLD_GPU" "$GPU/available_frequencies" &&
               echo "$OLD_GPU" > "$GPU/min_freq" ;;
        esac
        ;;
esac
