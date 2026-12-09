"""Build the frost aura's sounds (mono .ogg, for sounds placed at the caster) from layered CC0 clips.

    python tools/ice-sfx/aura.py common/src/main/resources/assets/godwand/sounds build/sfx/aura

Each sound is a list of clips as in cues.json, with "at" in seconds. Sources come from cues.json's table.
The aura: charge (AURA_CHARGE = 10 ticks, ends on the burst), burst, a seamless hum while held, a pressure
thump each AURA_PULSE (24 ticks), and the release when let go.
"""
import json, os, subprocess, sys
import numpy as np
sys.path.insert(0, os.path.dirname(__file__))
from mix import render, write_wav, SR

HERE = os.path.dirname(__file__)
SOURCES = json.load(open(os.path.join(HERE, "cues.json"), encoding="utf-8"))["sources"]

SOUNDS = {
    # 0.5 s inhale that lands on the burst: a reversed shatter and a reversed gust swelling in, the build-up's last breath
    "ice_aura_charge": (0.5, [
        {"src": "glass_slow", "at": -0.13, "rev": True, "from": 0.73, "to": 1.36, "gain": -6, "fin": 0.25},
        {"src": "wind_aura", "at": 0.0, "rev": True, "from": 4.91, "to": 5.41, "gain": -8, "fin": 0.3, "lp": 5000},
        {"src": "buildup", "at": 0.0, "from": 1.55, "to": 2.05, "gain": -9, "fin": 0.1},
    ]),
    # the release: a sub drop under a pressure crack, a cold gust blown out, crystal scattering, a shimmer that hangs
    "ice_aura_burst": (2.6, [
        {"src": "deep_stab", "at": 0.0, "to": 2.0, "gain": -2, "lp": 900, "fout": 0.8},
        {"src": "wham_shatter", "at": 0.0, "gain": -6, "hp": 300},
        {"src": "glass_hit", "at": 0.02, "gain": -10, "hp": 1500},
        {"src": "wind_aura", "at": 0.0, "from": 4.75, "to": 7.0, "gain": -6, "fout": 1.2, "hp": 150},
        {"src": "twinkle", "at": 0.12, "gain": -14, "fout": 1.0},
    ]),
    # held: roaring cold wind over a low pressure drone, faint crackle; cross-faded end to start so it loops clean
    "ice_aura_hum": (4.0, [
        {"src": "blizzard_loop", "at": 0.0, "from": 1.0, "to": 5.6, "gain": -6, "lp": 4000, "hp": 120},
        {"src": "metal_drone", "at": 0.0, "from": 3.0, "to": 7.6, "gain": -10, "lp": 400},
        {"src": "ice_thin", "at": 0.0, "from": 5.0, "to": 9.6, "gain": -14, "hp": 2000},
    ]),
    # each surge: a felt thump of pressure and a low whump of air, a small crack of ice on top
    "ice_aura_pulse": (1.3, [
        {"src": "juno_sub", "at": 0.0, "to": 1.3, "gain": -1, "lp": 220, "fout": 0.6},
        {"src": "whoosh_soft", "at": 0.0, "to": 1.0, "gain": -8, "lp": 1200, "fout": 0.5},
        {"src": "ice1", "at": 0.03, "from": 0.6, "to": 1.6, "gain": -14, "hp": 1500, "fout": 0.4},
    ]),
    # let go: the gust exhaled and falling, a last crystal ping dying away
    "ice_aura_release": (1.6, [
        {"src": "wind_aura", "at": 0.0, "from": 6.0, "to": 7.2, "gain": -8, "speed": 0.8, "lp": 3000, "fin": 0.05, "fout": 1.0},
        {"src": "crystal_ping", "at": 0.05, "to": 1.4, "gain": -14, "speed": 0.9, "fout": 1.0},
    ]),
}

XFADE = 0.5   # seconds the hum's tail is folded over its head


def build(length, clips, loop=False):
    tail = XFADE if loop else 0.0
    n = int((length + tail) * SR)
    y = np.zeros((n, 2), np.float32)
    for c in clips:
        y += render(c, os.path.expanduser(SOURCES[c["src"]]), 1, n)
    y = y.mean(1)
    if loop:   # fold the tail over the head with an equal-power cross-fade
        k = int(XFADE * SR); body = y[:n - k].copy(); t = np.linspace(0, 1, k)
        body[:k] = body[:k] * np.sin(t * np.pi / 2) + y[n - k:] * np.cos(t * np.pi / 2)
        y = body
    else:
        f = int(0.03 * SR); y[-f:] *= np.linspace(1, 0, f)
    return y / max(1e-6, np.abs(y).max()) * 10 ** (-1 / 20)


def main(out_dir, preview_dir):
    os.makedirs(preview_dir, exist_ok=True)
    for name, (length, clips) in SOUNDS.items():
        y = build(length, clips, loop=name.endswith("_hum"))
        wav = os.path.join(preview_dir, name + ".wav")
        write_wav(wav, np.stack([y, y], 1))
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", wav, "-ac", "1", "-c:a", "libvorbis", "-q:a", "6",
                        os.path.join(out_dir, name + ".ogg")], check=True)
        rms = 20 * np.log10(np.sqrt(np.mean(y * y)) + 1e-9)
        print(f"{name}: {len(y) / SR:.2f}s rms {rms:.1f} dBFS")


if __name__ == "__main__":
    main(*sys.argv[1:3])
