#!/system/bin/sh

MODDIR=${0%/*}
[ ! -f "$MODDIR/disable" ] || exit 0
[ "$(getprop ro.product.device)" = "N6iii" ] && [ "$(getprop ro.build.version.sdk)" = "31" ] || exit 0
for attempt in $(seq 1 60); do
    if [ "$(getprop sys.boot_completed)" = "1" ]; then
        overlay=dev.hificontrol.n6iii.statusicons
        cmd overlay enable --user 0 "$overlay" &&
            cmd overlay set-priority --user 0 "$overlay" highest
        exit $?
    fi
    sleep 2
done
exit 1
