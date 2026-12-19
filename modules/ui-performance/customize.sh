. "$MODPATH/controls.sh"
supported_device || abort "- This module is for Cayin N6iii on Android 12 only"
controls_ready || abort "- Expected CPU governors, display control or GPU frequencies are missing"
rm -f "$MODPATH/stop"

ui_print "- Cayin N6iii UI Performance"
ui_print "- CPU: performance on / schedutil off; GPU minimum: 600 MHz on / 320 MHz off"
