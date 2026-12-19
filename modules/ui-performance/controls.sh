# Shared by the boot service, Magisk installer and uninstall script.
CPU0=/sys/devices/system/cpu/cpufreq/policy0/scaling_governor
CPU4=/sys/devices/system/cpu/cpufreq/policy4/scaling_governor
GPU=/sys/class/kgsl/kgsl-3d0/devfreq
BACKLIGHT=/sys/class/backlight/panel0-backlight/bl_power
GPU_ON=600000000
GPU_OFF=320000000
CPU_ON=performance
CPU_OFF=schedutil

read_value() {
    IFS= read -r "$2" 2>/dev/null < "$1"
}

is_uint() {
    case "$1" in ''|*[!0-9]*) return 1 ;; esac
}

supported_device() {
    [ "$(getprop ro.product.model)" = N6iii ] && [ "$(getprop ro.build.version.release)" = 12 ]
}

controls_ready() {
    [ -w "$CPU0" ] && [ -w "$CPU4" ] && [ -w "$GPU/min_freq" ] &&
        [ -r "$GPU/max_freq" ] && [ -r "$BACKLIGHT" ] &&
        supports_governor "$CPU0" "$CPU_ON" && supports_governor "$CPU0" "$CPU_OFF" &&
        supports_governor "$CPU4" "$CPU_ON" && supports_governor "$CPU4" "$CPU_OFF" &&
        has_value "$GPU/available_frequencies" "$GPU_ON" &&
        has_value "$GPU/available_frequencies" "$GPU_OFF"
}

has_value() {
    read_value "$1" AVAILABLE || return 1
    case " $AVAILABLE " in
        *" $2 "*) return 0 ;;
        *) return 1 ;;
    esac
}

supports_governor() {
    has_value "${1%/*}/scaling_available_governors" "$2"
}

set_governor() {
    read_value "$1" CURRENT_GOVERNOR &&
        { [ "$CURRENT_GOVERNOR" = "$2" ] || write_checked "$1" "$2"; }
}

write_checked() {
    # KGSL may return EINVAL after applying a valid floor.
    { printf '%s\n' "$2" > "$1"; } 2>/dev/null || :
    read_value "$1" READBACK && [ "$READBACK" = "$2" ]
}

load_state() {
    {
        IFS= read -r OLD_CPU0 &&
        IFS= read -r OLD_CPU4 &&
        IFS= read -r OLD_GPU &&
        IFS= read -r SAVED_BOOT
    } 2>/dev/null < "$STATE" || return 1
    [ "$SAVED_BOOT" = "$BOOT_ID" ] && is_uint "$OLD_GPU"
}

restore_governor() {
    [ -n "$2" ] && read_value "$1" GOVERNOR && [ "$GOVERNOR" != "$2" ] || return 0
    case "$GOVERNOR" in "$CPU_ON"|"$CPU_OFF") ;; *) return 0 ;; esac
    supports_governor "$1" "$2" && write_checked "$1" "$2"
}

restore_state() {
    load_state || return 0
    restore_governor "$CPU0" "$OLD_CPU0" || :
    restore_governor "$CPU4" "$OLD_CPU4" || :
    read_value "$GPU/min_freq" CURRENT_MIN || return 0
    case "$CURRENT_MIN" in "$GPU_ON"|"$GPU_OFF") ;; *) return 0 ;; esac
    if [ "$CURRENT_MIN" != "$OLD_GPU" ] && read_value "$GPU/max_freq" CURRENT_MAX &&
            is_uint "$CURRENT_MAX" && [ "$OLD_GPU" -le "$CURRENT_MAX" ] &&
            has_value "$GPU/available_frequencies" "$OLD_GPU"; then
        write_checked "$GPU/min_freq" "$OLD_GPU"
    fi
}
