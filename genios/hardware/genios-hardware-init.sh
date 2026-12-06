#!/bin/sh
# GeniOS hardware discovery and best-effort driver initialization.
# Never changes disks or network configuration without user action.

LOG="/opt/genios/Cache/hardware.log"
mkdir -p /opt/genios/Cache /run
: > "$LOG"

log() { printf '%s\n' "$*" >> "$LOG"; }

# Ask the kernel to bind drivers to every enumerated PCI/USB device.
# modprobe accepts modalias strings and resolves them through modules.alias.
for bus in pci usb; do
    for device in /sys/bus/"$bus"/devices/*; do
        [ -r "$device/modalias" ] || continue
        alias="$(cat "$device/modalias" 2>/dev/null)"
        [ -n "$alias" ] || continue
        if command -v modprobe >/dev/null 2>&1; then
            modprobe "$alias" >>"$LOG" 2>&1 || true
        fi
    done
done

# Common laptop audio, Bluetooth, Wi-Fi and wired-network modules.
# These are harmless attempts: absent modules are simply skipped.
if command -v modprobe >/dev/null 2>&1; then
    # Input stack for legacy laptop PS/2 touchpads/keyboards and USB HID devices.
    for module in i8042 atkbd psmouse serio_raw evdev usbhid hid_generic hid_multitouch; do
        modprobe "$module" >>"$LOG" 2>&1 || true
    done
    for module in snd_hda_intel snd_hda_codec snd_hda_codec_generic snd_hda_codec_realtek \
                  snd_usb_audio snd_pcm snd_timer soundcore btusb bluetooth btrtl btintel \
                  btbcm btbuff iwlwifi iwlmvm ath9k ath9k_common ath9k_hw b43 brcmsmac \
                  brcmfmac rtl8xxxu rtw88_pci r8169 e1000e e1000 tg3 atl1c; do
        modprobe "$module" >>"$LOG" 2>&1 || true
    done
fi

# Record what the kernel actually detected; do not claim a device works
# merely because a module load was attempted.
{
    echo "=== Interfaces réseau ==="
    for item in /sys/class/net/*; do
        [ -e "$item" ] && echo "${item##*/}"
    done
    echo "=== Audio ==="
    for item in /sys/class/sound/*; do
        [ -e "$item" ] && echo "${item##*/}"
    done
    echo "=== Bluetooth ==="
    for item in /sys/class/bluetooth/*; do
        [ -e "$item" ] && echo "${item##*/}"
    done
    echo "=== Périphériques USB ==="
    for item in /sys/bus/usb/devices/*; do
        [ -e "$item" ] && echo "${item##*/}"
    done
} >> "$LOG"

# Firmware is supplied in /lib/firmware by the ISO build when available.
# The kernel requests individual files on demand.
log "Initialisation matérielle terminée (voir /sys et /proc pour l'état réel)."
