#!/system/bin/sh
# Runs as root at every boot (Magisk late_start service).
#
# Wi-Fi watchdog (safety net). This clock's MediaTek Wi-Fi firmware can stop transmitting while
# still "connected" (dmesg: "[CCA] Change SRC ... SRC 0x2, Reason 0x1", then PendingPKT; ping: "No
# buffer space available"). The module's patched firmware should prevent that (see
# clock/patch_wifi_fw.py); if it happens anyway, a fresh connection clears it.
# Every 15 s: stalled = a ping to the current default gateway fails with "No buffer space", or
# fails while the gateway's ARP entry is FAILED/INCOMPLETE (not even ARP gets out). A gateway that
# just ignores pings doesn't count. Restart Wi-Fi after 2 stalled checks in a row, and back off if
# restarts don't help. No hard-coded addresses, so it works on any network.
# Magisk runs this with busybox's applets first in PATH: always use the system's ip and ping.
IP=/system/bin/ip
PING=/system/bin/ping
(
    sleep 60  # let Wi-Fi come up after boot
    misses=0
    backoff=30
    while true; do
        gw=$($IP route show table wlan0 2>/dev/null | awk '/^default/ { print $3; exit }')
        if [ -n "$gw" ] && $IP link show wlan0 2>/dev/null | grep -q "state UP"; then
            out=$($PING -c1 -W3 -I wlan0 "$gw" 2>&1)
            if [ $? -eq 0 ]; then
                stalled=0
            elif echo "$out" | grep -q "No buffer space"; then
                stalled=1
            elif $IP neigh show "$gw" dev wlan0 2>/dev/null | grep -qE "FAILED|INCOMPLETE"; then
                stalled=1
            else
                stalled=0
            fi
            if [ "$stalled" -eq 0 ]; then
                misses=0
                backoff=30
            else
                misses=$((misses + 1))
                if [ "$misses" -ge 2 ]; then
                    /system/bin/log -t bedsideclock "Wi-Fi stalled (gateway $gw unreachable): restarting Wi-Fi"
                    /system/bin/svc wifi disable; sleep 2; /system/bin/svc wifi enable
                    misses=0
                    sleep "$backoff"
                    [ "$backoff" -lt 1800 ] && backoff=$((backoff * 2))
                fi
            fi
        fi
        sleep 15
    done
) &
