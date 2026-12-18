#!/system/bin/sh

[ "$(getprop ro.product.device)" = "N6iii" ] && [ "$(getprop ro.build.version.sdk)" = "31" ] ||
    abort "This theme requires Cayin N6iii on Android 12 (API 31)."

ui_print "- Graphite quick settings and outline navigation icons"
set_perm_recursive "$MODPATH/system" 0 0 0755 0644
set_perm "$MODPATH/service.sh" 0 0 0755
