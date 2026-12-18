#!/system/bin/sh

MODDIR=${0%/*}
[ ! -f "$MODDIR/disable" ] || exit 3
[ "$(getprop ro.product.device)" = "N6iii" ] && [ "$(getprop ro.build.version.sdk)" = "31" ] || exit 3

state_file=/data/adb/hifi_n6iii_theme
previous=copper
if [ -f "$state_file" ]; then
    read -r previous < "$state_file"
fi
case "$previous" in copper|sapphire|silver|android) ;; *) previous=copper ;; esac

theme=${1:-$previous}
case "$theme" in copper|sapphire|silver|android) ;; *) exit 2 ;; esac

choose_theme() {
    case "$1" in
        copper) suffix="" ;;
        sapphire|silver) suffix=".$1" ;;
        android)
            for suffix in "" .sapphire .silver; do
                cmd overlay disable --user 0 "dev.hificontrol.n6iii.systemui$suffix" || return 1
                cmd overlay disable --user 0 "dev.hificontrol.n6iii.palette$suffix" || return 1
            done
            return 0
            ;;
    esac

    palette="dev.hificontrol.n6iii.palette$suffix"
    systemui="dev.hificontrol.n6iii.systemui$suffix"
    cmd overlay enable-exclusive --user 0 --category "$palette" &&
        cmd overlay enable-exclusive --user 0 --category "$systemui" &&
        cmd overlay list --user 0 "$palette" | grep -Fqx "[x] $palette" &&
        cmd overlay list --user 0 "$systemui" | grep -Fqx "[x] $systemui"
}

systemui_theme_is_active() {
    case "$1" in
        copper) suffix="" ;;
        sapphire|silver) suffix=".$1" ;;
        android)
            ! cmd overlay list --user 0 com.android.systemui | grep -q '^\[x\] dev.hificontrol.n6iii.systemui'
            return
            ;;
    esac
    package="dev.hificontrol.n6iii.systemui$suffix"
    cmd overlay list --user 0 "$package" | grep -Fqx "[x] $package"
}

refresh_systemui() {
    set -- $(pidof com.android.systemui)
    [ "$#" -gt 0 ] || return 0
    [ "$#" -eq 1 ] || return 1
    old_pid=$1
    case "$old_pid" in *[!0-9]*) return 1 ;; esac

    return_to_screen=false
    policy=$(dumpsys window policy)
    if printf '%s\n' "$policy" | grep -Eq '^[[:space:]]*showing=false$' &&
        printf '%s\n' "$policy" | grep -Eq '^[[:space:]]*secure=false$' &&
        dumpsys power | grep -q 'mWakefulness=Awake'; then
        return_to_screen=true
    fi

    # Android 12 keeps both navigation and status icon tints in the SystemUI process.
    [ "$(pidof com.android.systemui)" = "$old_pid" ] || return 0
    kill -TERM "$old_pid" || return 1

    count=0
    while [ "$count" -lt 38 ]; do
        new_pid=$(pidof com.android.systemui)
        if [ -n "$new_pid" ] && [ "$new_pid" != "$old_pid" ] &&
            dumpsys window windows | grep -q 'Window{.*NavigationBar0'; then
            if [ "$return_to_screen" = true ] &&
                dumpsys window policy | grep -Eq '^[[:space:]]*secure=false$'; then
                input keyevent WAKEUP
                sleep .35
                wm dismiss-keyguard
            fi
            return 0
        fi
        count=$((count + 1))
        sleep .2
    done
    log -t HiFiSystemTheme "Timed out waiting for SystemUI after applying $theme"
    return 0
}

reload_icons=false
if [ "$theme" != "$previous" ] || ! systemui_theme_is_active "$theme"; then
    reload_icons=true
fi

if ! choose_theme "$theme"; then
    choose_theme "$previous"
    exit 1
fi

umask 077
if ! printf '%s\n' "$theme" > "$state_file.new" || ! mv -f "$state_file.new" "$state_file"; then
    choose_theme "$previous"
    exit 1
fi

if [ "$reload_icons" = true ]; then
    refresh_systemui
fi
