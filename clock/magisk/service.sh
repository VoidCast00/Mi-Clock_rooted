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
# adb over Wi-Fi, so the clock can be looked after from a computer on the same home network
# (adb connect <clock's address>:5555). Only private-network addresses (and the clock itself) may
# reach port 5555, and adb still needs that computer's key to be accepted on the clock
# (ro.adb.secure), so being on the Wi-Fi isn't enough to get in.
for ipt in iptables ip6tables; do
    $ipt -D INPUT -p tcp --dport 5555 -j DROP 2>/dev/null
    $ipt -I INPUT -p tcp --dport 5555 -j DROP
    $ipt -I INPUT -i lo -p tcp --dport 5555 -j ACCEPT
done
for net in 192.168.0.0/16 10.0.0.0/8 172.16.0.0/12; do
    iptables -I INPUT -i wlan0 -s "$net" -p tcp --dport 5555 -j ACCEPT
done
setprop service.adb.tcp.port 5555
stop adbd
start adbd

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
