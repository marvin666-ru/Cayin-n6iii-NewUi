MODEL="$(getprop ro.product.model)"
[ "$MODEL" = "N6iii" ] || abort "- This module is for Cayin N6iii only (found: $MODEL)"

CPU0=/sys/devices/system/cpu/cpufreq/policy0/scaling_governor
CPU4=/sys/devices/system/cpu/cpufreq/policy4/scaling_governor
GPU=/sys/class/kgsl/kgsl-3d0/devfreq
[ -f "$CPU0" ] && [ -f "$CPU4" ] && [ -f "$GPU/min_freq" ] &&
    [ -r /sys/class/backlight/panel0-backlight/bl_power ] || abort "- Expected CPU/GPU/display controls are missing"
grep -qw 600000000 "$GPU/available_frequencies" || abort "- GPU does not support 600 MHz"
grep -qw 320000000 "$GPU/available_frequencies" || abort "- GPU does not support 320 MHz"
rm -f "$MODPATH/stop"

ui_print "- Cayin N6iii UI Performance"
ui_print "- CPU: performance governor; GPU minimum: 600 MHz on / 320 MHz off"
ui_print "- No audio, app, logging, network or OTA settings are changed"
