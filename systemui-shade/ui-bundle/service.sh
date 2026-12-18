#!/system/bin/sh
MODDIR=${0%/*}
[ ! -f "$MODDIR/disable" ] || exit 0
[ "$(getprop ro.product.device)" = "N6iii" ] || exit 0
[ "$(getprop ro.build.version.sdk)" = "31" ] || exit 0

# The theme restores the selected palette after Android boots. Run the status
# icon priority step afterwards so the Cayin indicators keep their final icons.
/system/bin/sh "$MODDIR/service-theme.sh"
theme_result=$?
/system/bin/sh "$MODDIR/service-status.sh"
status_result=$?

# The platform exception covers default grants. An existing Cayin user may
# already have completed Android's default-permission provisioning.
media_result=0
if [ "$(getprop sys.boot_completed)" = 1 ] && [ ! -f "$MODDIR/media-access-checked" ]; then
    package=dev.hificontrol.n6launcher
    permission=android.permission.READ_EXTERNAL_STORAGE
    paths=$(pm path --user 0 "$package")
    if printf '%s\n' "$paths" | grep -Eq '^package:/system_ext/priv-app/HiFiControlQuickstep/HiFiControlQuickstep\.apk$'; then
        state=$(dumpsys package "$package" | awk -v permission="$permission" '
            /^[[:space:]]*User [0-9]+:/ { owner = ($2 == "0:") }
            owner && $1 == permission ":" && $2 ~ /^granted=/ { print; exit }
        ')
        case "$state" in
            *granted=true*|*USER_SET*|*USER_FIXED*|*POLICY_FIXED*|*SYSTEM_FIXED*)
                touch "$MODDIR/media-access-checked" || media_result=1 ;;
            *granted=false*)
                pm grant --user 0 "$package" "$permission" &&
                    touch "$MODDIR/media-access-checked" || media_result=1 ;;
            *) media_result=1 ;;
        esac
    fi
fi

if [ "$theme_result" -ne 0 ] || [ "$status_result" -ne 0 ] || [ "$media_result" -ne 0 ]; then
    log -t HiFiUiBundle "startup theme=$theme_result status_icons=$status_result media_access=$media_result"
    exit 1
fi
