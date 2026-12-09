#!/usr/bin/env python3
"""Adaptive GPU profile provider shared by GeniOS .MDC applications and games."""
import json
import os
import pathlib
import subprocess
import sys
import time

HOME = pathlib.Path(os.environ.get("HOME", "/opt/genios/Users"))
CONFIG = HOME / ".config/genios/gpu-performance.properties"
STATE = HOME / ".cache/genios/gpu-auto-state.json"


def _properties(path=CONFIG):
    values = {}
    try:
        for line in pathlib.Path(path).read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if line and not line.startswith("#") and "=" in line:
                key, value = line.split("=", 1)
                values[key.strip()] = value.strip()
    except OSError:
        pass
    return values


def _run(*args):
    try:
        result = subprocess.run(args, text=True, stdout=subprocess.PIPE,
                                stderr=subprocess.DEVNULL, timeout=2, check=False)
        return result.stdout.strip() if result.returncode == 0 else ""
    except (OSError, subprocess.SubprocessError):
        return ""


def detect_gpu():
    nvidia = _run("nvidia-smi", "--query-gpu=name,memory.used,memory.total,utilization.gpu",
                  "--format=csv,noheader,nounits")
    if nvidia:
        fields = [part.strip() for part in nvidia.splitlines()[0].split(",")]
        if len(fields) >= 4:
            try:
                return {"name": fields[0], "vendor": "nvidia",
                        "used_mb": int(fields[1]), "total_mb": int(fields[2]),
                        "utilization": int(fields[3])}
            except ValueError:
                pass
    drm = pathlib.Path("/sys/class/drm")
    try:
        for card in sorted(drm.glob("card[0-9]*")):
            used = card / "device/mem_info_vram_used"
            total = card / "device/mem_info_vram_total"
            busy = card / "device/gpu_busy_percent"
            if used.exists() and total.exists():
                used_mb = int(used.read_text().strip()) // (1024 * 1024)
                total_mb = int(total.read_text().strip()) // (1024 * 1024)
                utilization = int(busy.read_text().strip()) if busy.exists() else None
                return {"name": "GPU AMD/DRM", "vendor": "amd",
                        "used_mb": used_mb, "total_mb": total_mb,
                        "utilization": utilization}
    except (OSError, ValueError):
        pass
    pci = _run("sh", "-c", "lspci 2>/dev/null | grep -Ei 'VGA compatible controller|3D controller|Display controller' | head -n 1")
    vendor = "intel" if "intel" in pci.lower() else ("amd" if "amd" in pci.lower() else "unknown")
    return {"name": pci or "GPU non identifié", "vendor": vendor,
            "used_mb": None, "total_mb": None, "utilization": None}


def _previous_auto_mode():
    try:
        return json.loads(STATE.read_text(encoding="utf-8")).get("mode", "balanced")
    except (OSError, ValueError, AttributeError):
        return "balanced"


def _save_auto_mode(mode):
    try:
        STATE.parent.mkdir(parents=True, exist_ok=True)
        temp = STATE.with_suffix(".tmp")
        temp.write_text(json.dumps({"mode": mode}), encoding="utf-8")
        temp.replace(STATE)
    except OSError:
        pass


def get_profile(config_path=CONFIG):
    settings = _properties(config_path)
    mode = settings.get("mode", "auto").lower()
    if mode not in ("auto", "performance", "balanced", "economy", "off"):
        mode = "auto"
    # Backward compatibility with the old on/off switch.
    if settings.get("enabled", "true").lower() == "false":
        mode = "off"
    gpu = detect_gpu()
    used, total = gpu["used_mb"], gpu["total_mb"]
    pressure = (used / total) if isinstance(used, int) and isinstance(total, int) and total > 0 else None
    if mode == "auto":
        previous = _previous_auto_mode()
        if pressure is None:
            effective = "balanced"
        elif pressure >= 0.85:
            effective = "economy"
        elif pressure >= 0.70:
            effective = "balanced"
        elif pressure <= 0.60:
            effective = "performance" if (gpu.get("utilization") or 0) < 90 else "balanced"
        else:
            effective = previous if previous in ("performance", "balanced", "economy") else "balanced"
        _save_auto_mode(effective)
    else:
        effective = mode
    presets = {
        "performance": ("Élevée", 100, False, 0),
        "balanced": ("Moyenne", 90, False, 60),
        "economy": ("Faible", 70, True, 45),
        "off": ("Moyenne", 100, False, 0),
    }
    texture, scale, reduced, fps = presets[effective]
    if mode == "off":
        texture = settings.get("textureQuality", texture)
        scale = int(settings.get("renderScale", "100").replace("%", "").strip()) if settings.get("renderScale", "100").replace("%", "").strip().isdigit() else scale
        reduced = settings.get("reducedEffects", "false").lower() == "true"
        fps = 0
    return {
        "mode": mode, "effective_mode": effective, "gpu": gpu["name"],
        "vendor": gpu["vendor"], "vram_used_mb": used, "vram_total_mb": total,
        "vram_pressure": round(pressure, 3) if pressure is not None else None,
        "texture_quality": texture, "render_scale": scale,
        "reduced_effects": reduced, "fps_limit": fps,
        "streaming": settings.get("streaming", "true").lower() == "true",
        "updated_at": int(time.time()),
    }


def write_profile(path):
    profile = get_profile()
    target = pathlib.Path(path)
    target.parent.mkdir(parents=True, exist_ok=True)
    temporary = target.with_suffix(target.suffix + ".tmp")
    temporary.write_text(json.dumps(profile, separators=(",", ":")), encoding="utf-8")
    temporary.replace(target)
    return profile


def monitor_profile(path, pid):
    target_pid = int(pid)
    while pathlib.Path("/proc/%d" % target_pid).exists():
        try:
            write_profile(path)
        except OSError:
            pass
        time.sleep(3)


def main(argv):
    if len(argv) >= 2 and argv[1] == "monitor" and len(argv) == 4:
        monitor_profile(argv[2], argv[3])
        return 0
    print(json.dumps(get_profile(), ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
