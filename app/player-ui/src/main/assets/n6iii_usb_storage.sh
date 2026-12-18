#!/system/bin/sh
# Cayin N6iii microSD USB Mass Storage controller. Run as root.
BASE=/data/local/tmp/n6iii-usb-storage
CARD=/dev/block/mmcblk0p1
VOLUME=public:179,1
LUN=/config/usb_gadget/g1/functions/mass_storage.0/lun.0
SCRIPT=$BASE/control.sh
RULE='kernel n6iii_ums_card blk_file { open read write getattr ioctl }'

mkdir -p "$BASE" || exit 1
chmod 700 "$BASE"

mounted() { sm list-volumes all | grep -q '^public:179,1 mounted '; }
active() {
    [ "$(getprop sys.usb.config)" = 'mass_storage,adb' ] &&
    { [ -f "$BASE/active" ] || [ "$(cat "$LUN/file" 2>/dev/null)" = "$CARD" ]; }
}
status() {
    if active; then echo 'ok:active'
    elif [ -f "$BASE/recovery" ]; then echo 'ok:recovery'
    elif mounted; then echo 'ok:idle'
    elif [ ! -b "$CARD" ]; then echo 'ok:no_card'
    else echo 'ok:unmounted'
    fi
}
restore_usb() {
    original=$(cat "$BASE/original_usb" 2>/dev/null)
    case "$original" in
        adb|mtp|mtp,adb|ptp|ptp,adb) ;;
        *) original=adb ;;
    esac
    setprop sys.usb.config "$original"
    attempt=0
    while [ "$(getprop sys.usb.state)" != "$original" ] && [ "$attempt" -lt 12 ]; do
        sleep 1
        attempt=$((attempt + 1))
    done
    [ "$(getprop sys.usb.state)" = "$original" ]
}
restore() {
    reason=$1
    if ! restore_usb; then echo 'error:usb_restore'; return 1; fi
    if ! echo '' > "$LUN/file"; then echo 'error:usb_detach'; return 1; fi
    if [ -b "$CARD" ]; then
        if ! chcon u:object_r:block_device:s0 "$CARD"; then
            echo 'error:card_label_restore'; return 1
        fi
    fi
    magiskpolicy --live "deny $RULE" >/dev/null 2>&1
    rm -f "$BASE/active"
    if [ "$reason" = emergency ]; then
        : > "$BASE/recovery"
        echo 'ok:recovery'
    else
        sm mount "$VOLUME" >/dev/null 2>&1
        if mounted; then
            rm -f "$BASE/recovery"
            echo 'ok:idle'
        else
            : > "$BASE/recovery"
            echo 'error:card_mount'
            return 1
        fi
    fi
}
unlock() {
    rm -f "$BASE/lockdir/pid"
    rmdir "$BASE/lockdir" 2>/dev/null
}
lock() {
    attempt=0
    while ! mkdir "$BASE/lockdir" 2>/dev/null; do
        owner=$(cat "$BASE/lockdir/pid" 2>/dev/null)
        case "$owner" in
            ''|*[!0-9]*) ;;
            *) if ! kill -0 "$owner" 2>/dev/null; then
                   rm -f "$BASE/lockdir/pid"
                   rmdir "$BASE/lockdir" 2>/dev/null
               fi ;;
        esac
        attempt=$((attempt + 1))
        if [ "$attempt" -ge 10 ]; then echo 'error:busy'; exit 1; fi
        sleep 1
    done
    echo $$ > "$BASE/lockdir/pid"
    trap 'unlock' EXIT
}
check_usb_device() {
    [ "$(getprop ro.product.model)" = N6iii ] &&
    [ "$(getprop sys.usb.configfs)" = 1 ]
}
check_device() {
    check_usb_device && [ -b "$CARD" ] && [ -d "$LUN" ]
}
usb_connected() {
    usb_state=$(dumpsys usb)
    echo "$usb_state" | grep -q 'connected=true' &&
    echo "$usb_state" | grep -q 'configured=true'
}

usb_status() {
    config=$(getprop sys.usb.config)
    case "$config" in
        mass_storage|mass_storage,adb) mode=card ;;
        mtp|mtp,adb) mode=mtp ;;
        audio|audio,adb) mode=audio ;;
        audio_nopower|audio_nopower,adb) mode=audio_nopower ;;
        adb|none|'') mode=charging ;;
        *) mode=other ;;
    esac
    port=$(settings get global vendor.usb.port_type 2>/dev/null)
    case "$port" in dual|source|sink) ;; *) port=dual ;; esac
    debug=$(settings get global adb_enabled 2>/dev/null)
    [ "$debug" = 1 ] || debug=0
    echo "ok:$mode|$port|$debug"
}
set_usb_mode() {
    lock
    if ! check_usb_device; then echo 'error:unsupported'; return 1; fi
    if active || [ -f "$BASE/recovery" ]; then echo 'error:card_active'; return 1; fi
    case "$1" in mtp|audio|audio_nopower|charging) ;; *) echo 'error:usb_mode'; return 1 ;; esac
    previous=$(getprop sys.usb.config)
    debug=$(settings get global adb_enabled 2>/dev/null)
    if [ "$1" = charging ]; then
        if [ "$debug" = 1 ]; then target=adb; else target=none; fi
    elif [ "$debug" = 1 ]; then target="$1,adb"
    else target="$1"
    fi
    setprop sys.usb.config "$target"
    attempt=0
    while [ "$(getprop sys.usb.state)" != "$target" ] && [ "$attempt" -lt 12 ]; do
        sleep 1
        attempt=$((attempt + 1))
    done
    if [ "$(getprop sys.usb.state)" != "$target" ]; then
        echo 'error:usb_switch'
        return 1
    fi
    # The Cayin UAC gadget can leave adbd detached after returning to a data mode.
    # Repeating the normal debugging toggle rebinds the ADB interface.
    case "$previous:$1:$debug" in
        audio:audio:*|audio_nopower:audio_nopower:*|*:audio:*|*:audio_nopower:*) ;;
        audio:*:1|audio,adb:*:1|audio_nopower:*:1|audio_nopower,adb:*:1)
            settings put global adb_enabled 0
            sleep 1
            settings put global adb_enabled 1
            sleep 2
            [ "$(getprop sys.usb.config)" = "$target" ] || setprop sys.usb.config "$target"
            ;;
    esac
    usb_status
}
set_usb_port() {
    lock
    if ! check_usb_device; then echo 'error:unsupported'; return 1; fi
    if active || [ -f "$BASE/recovery" ]; then echo 'error:card_active'; return 1; fi
    case "$1" in dual|source|sink) ;; *) echo 'error:usb_port'; return 1 ;; esac
    setprop vendor.usb.port_type "$1"
    settings put global vendor.usb.port_type "$1"
    usb_status
}
set_usb_debug() {
    lock
    if ! check_usb_device; then echo 'error:unsupported'; return 1; fi
    if active || [ -f "$BASE/recovery" ]; then echo 'error:card_active'; return 1; fi
    case "$1" in 0|1) ;; *) echo 'error:usb_debug'; return 1 ;; esac
    settings put global adb_enabled "$1" || { echo 'error:usb_debug'; return 1; }
    usb_status
}

case "$1" in
    status) status ;;
    usb_status) usb_status ;;
    usb_mode_mtp) set_usb_mode mtp ;;
    usb_mode_audio) set_usb_mode audio ;;
    usb_mode_audio_nopower) set_usb_mode audio_nopower ;;
    usb_mode_charging) set_usb_mode charging ;;
    usb_port_dual) set_usb_port dual ;;
    usb_port_source) set_usb_port source ;;
    usb_port_sink) set_usb_port sink ;;
    usb_debug_on) set_usb_debug 1 ;;
    usb_debug_off) set_usb_debug 0 ;;
    enable)
        lock
        if active; then echo 'ok:active'; exit 0; fi
        if [ -f "$BASE/recovery" ]; then echo 'error:needs_recovery'; exit 1; fi
        if ! check_device; then echo 'error:unsupported'; exit 1; fi
        if ! mounted; then echo 'error:card_unavailable'; exit 1; fi
        if ! usb_connected; then echo 'error:usb_disconnected'; exit 1; fi
        original=$(getprop sys.usb.config)
        case "$original" in
            adb|mtp|mtp,adb|ptp|ptp,adb) ;;
            *) echo 'error:card_usb_mode'; exit 1 ;;
        esac
        echo "$original" > "$BASE/original_usb"
        success=0
        trap 'if [ "$success" -ne 1 ]; then restore manual >/dev/null 2>&1; fi; unlock' EXIT
        sm unmount "$VOLUME" >/dev/null 2>&1
        if mounted; then echo 'error:card_busy'; exit 1; fi
        if ! magiskpolicy --live 'type n6iii_ums_card dev_type' "allow $RULE" >/dev/null 2>&1; then
            echo 'error:policy'; exit 1
        fi
        if ! chcon u:object_r:n6iii_ums_card:s0 "$CARD"; then
            echo 'error:card_label'; exit 1
        fi
        if ! echo 0 > "$LUN/ro" || [ "$(cat "$LUN/ro")" != 0 ]; then
            echo 'error:write_mode'; exit 1
        fi
        if ! echo "$CARD" > "$LUN/file"; then echo 'error:card_attach'; exit 1; fi
        setprop sys.usb.config mass_storage,adb
        attempt=0
        while [ "$(getprop sys.usb.state)" != 'mass_storage,adb' ] && [ "$attempt" -lt 12 ]; do
            sleep 1
            attempt=$((attempt + 1))
        done
        if [ "$(getprop sys.usb.state)" != 'mass_storage,adb' ]; then
            echo 'error:usb_switch'; exit 1
        fi
        : > "$BASE/active"
        success=1
        nohup sh "$SCRIPT" watch </dev/null >"$BASE/watch.log" 2>&1 &
        echo 'ok:active'
        ;;
    disable)
        lock
        if ! active && [ ! -f "$BASE/active" ]; then status; exit 0; fi
        restore manual
        ;;
    emergency)
        lock
        if active || [ -f "$BASE/active" ]; then restore emergency; fi
        ;;
    recover)
        lock
        if active; then echo 'error:still_active'; exit 1; fi
        if [ ! -f "$BASE/recovery" ]; then status; exit 0; fi
        if ! check_device; then echo 'error:unsupported'; exit 1; fi
        if [ "$(getprop sys.usb.config)" = 'mass_storage,adb' ]; then
            echo 'error:still_active'; exit 1
        fi
        sm mount "$VOLUME" >/dev/null 2>&1
        if mounted; then
            rm -f "$BASE/recovery"
            echo 'ok:idle'
        else
            echo 'error:card_mount'
            exit 1
        fi
        ;;
    watch)
        sleep 12
        lost=0
        while [ -f "$BASE/active" ]; do
            if usb_connected; then lost=0
            else lost=$((lost + 1)); fi
            if [ "$lost" -ge 2 ]; then
                sh "$SCRIPT" emergency
                exit
            fi
            sleep 5
        done
        ;;
    *) echo 'error:action'; exit 1 ;;
esac
