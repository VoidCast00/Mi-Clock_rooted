#!/usr/bin/env python3
"""One-time setup: let the clock control a Mi LED Desk Lamp 1S (HomeKit) by itself, over Wi-Fi.

The clock speaks HomeKit to the lamp directly, but pairing (with the 8-digit code on the lamp's
base) is easier from a PC, so it happens here once:

  1. pair <lamp-homekit-id>   pair this PC with the lamp. The lamp must be unpaired (reset it with
                              the pin hole) and on the same Wi-Fi as the clock. Asks for the code.
                              The id is the "id=" of the lamp's `_hap._tcp` service, e.g. from
                              `avahi-browse -rt _hap._tcp`.
  2. add-clock                add the clock as an admin controller (the app must be installed and
                              started once, so it has made its key) and give it the lamp's public
                              details (address, id, public key).
  3. release-pc               remove this PC from the lamp: from then on only the clock controls it.

Needs: pip install aiohomekit (and zeroconf); adb with root on the clock (Magisk).
The PC's pairing keys live in ~/.config/bedside-clock/lamp_homekit.json (secret, chmod 600) until
step 3 deletes them. Nothing secret is printed.
"""
import asyncio
import getpass
import json
import os
import subprocess
import sys
from pathlib import Path

from aiohomekit import Controller
from aiohomekit.characteristic_cache import CharacteristicCacheMemory
from zeroconf.asyncio import AsyncServiceBrowser, AsyncZeroconf

PAIRING_FILE = Path.home() / ".config/bedside-clock/lamp_homekit.json"
APP_FILES = "/data/data/local.smartclock/files"


def adb_root(command: str, stdin: str | None = None) -> str:
    result = subprocess.run(["adb", "shell", f"su -c '{command}'"], input=stdin,
                            capture_output=True, text=True, timeout=20)
    if result.returncode:
        raise RuntimeError(f"adb failed: {result.stderr.strip() or result.stdout.strip()}")
    return result.stdout


async def with_controller(work):
    async with AsyncZeroconf() as azc:
        AsyncServiceBrowser(azc.zeroconf, ["_hap._tcp.local.", "_hap._udp.local."], handlers=[lambda **kw: None])
        controller = Controller(async_zeroconf_instance=azc, char_cache=CharacteristicCacheMemory())
        await controller.async_start()
        try:
            await asyncio.sleep(3)  # let discovery see the lamp
            return await work(controller)
        finally:
            await controller.async_stop()


async def pair(controller, lamp_id: str):
    code = os.environ.get("HOMEKIT_CODE") or getpass.getpass("HomeKit code from the lamp's base (123-45-678): ")
    digits = "".join(c for c in code if c.isdigit())
    if len(digits) != 8:
        sys.exit("The code has 8 digits.")
    device = await controller.async_find(lamp_id.lower())
    finish = await device.async_start_pairing("lamp")
    pairing = await finish(f"{digits[:3]}-{digits[3:5]}-{digits[5:]}")
    PAIRING_FILE.parent.mkdir(mode=0o700, exist_ok=True)
    PAIRING_FILE.touch(mode=0o600)
    PAIRING_FILE.chmod(0o600)
    PAIRING_FILE.write_text(json.dumps(pairing.pairing_data))
    await pairing.close()
    print("This PC is paired with the lamp.")


async def add_clock(controller):
    data = json.loads(PAIRING_FILE.read_text())
    clock = json.loads(adb_root(f"cat {APP_FILES}/lamp_controller.pub"))
    pairing = controller.load_pairing("lamp", data)
    existing = {p["pairingId"]: p for p in await pairing.list_pairings()}
    if existing.get(clock["id"], {}).get("publicKey", "").lower() == clock["ltpk"].lower():
        print("The clock is already paired with the lamp.")
    else:
        # Admin, so the PC can remove itself afterwards and the clock is the lamp's only controller.
        await pairing.add_pairing(clock["id"], clock["ltpk"], "Admin")
        print("Added the clock to the lamp.")
    await pairing.close()
    accessory = {"host": data["AccessoryIP"], "port": data["AccessoryPort"],
                 "pairing_id": data["AccessoryPairingID"], "ltpk": data["AccessoryLTPK"]}
    target = f"{APP_FILES}/lamp_accessory.json"
    adb_root(f"cat > {target} && chown $(stat -c %u:%g {APP_FILES}) {target} && chmod 600 {target} "
             f"&& restorecon {target}", stdin=json.dumps(accessory))
    print("Lamp details saved on the clock. Restart the app (or reboot) and it connects by itself.")


async def release_pc(controller):
    data = json.loads(PAIRING_FILE.read_text())
    pairing = controller.load_pairing("lamp", data)
    others = [p for p in await pairing.list_pairings() if p["pairingId"] != data["iOSPairingId"]]
    if not any(p.get("controllerType") == "admin" for p in others):
        sys.exit("The clock isn't an admin controller of the lamp yet: run add-clock first.")
    await pairing.remove_pairing(data["iOSPairingId"])
    await pairing.close()
    PAIRING_FILE.unlink()
    print("This PC is no longer paired with the lamp; only the clock controls it now.")


def main():
    if len(sys.argv) < 2 or sys.argv[1] not in ("pair", "add-clock", "release-pc"):
        sys.exit(__doc__)
    step = sys.argv[1]
    if step == "pair":
        if len(sys.argv) < 3:
            sys.exit("usage: pair-lamp.py pair <lamp-homekit-id>")
        asyncio.run(with_controller(lambda c: pair(c, sys.argv[2])))
    elif step == "add-clock":
        asyncio.run(with_controller(add_clock))
    else:
        asyncio.run(with_controller(release_pc))


if __name__ == "__main__":
    main()
