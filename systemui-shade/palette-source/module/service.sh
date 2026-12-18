#!/system/bin/sh

MODDIR=${0%/*}
[ -f "$MODDIR/disable" ] && exit 0
[ "$(getprop ro.product.device)" = "N6iii" ] || exit 0
[ "$(getprop ro.build.version.sdk)" = "31" ] || exit 0

attempt=0
while [ "$(getprop sys.boot_completed)" != "1" ]; do
    [ "$attempt" -lt 90 ] || exit 1
    attempt=$((attempt + 1))
    sleep 2
done

if /system/bin/sh "$MODDIR/theme.sh"; then
    log -t HiFiSystemTheme "Cayin theme enabled"
else
    log -t HiFiSystemTheme "Cayin theme could not be enabled"
    exit 1
fi
