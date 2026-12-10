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
    # (owner, 2026-12-10: "âm thanh aura hơi ồn quá") remade softer: no roaring blizzard, no hard shatter, each sound's peak set lower
    # 0.5 s inhale that lands on the burst: a reversed gust and a breath of glass swelling in
    "ice_aura_charge": (0.5, -9, [
        {"src": "glass_slow", "at": -0.13, "rev": True, "from": 0.73, "to": 1.36, "gain": -10, "fin": 0.3, "lp": 6000},
        {"src": "wind_aura", "at": 0.0, "rev": True, "from": 4.91, "to": 5.41, "gain": -6, "fin": 0.35, "lp": 3000},
    ]),
    # the release: a soft low bloom, a cold breath blown out, a shimmer that hangs
    "ice_aura_burst": (2.6, -6, [
        {"src": "deep_stab", "at": 0.0, "to": 2.0, "gain": -4, "lp": 600, "fin": 0.02, "fout": 1.0},
        {"src": "wind_aura", "at": 0.0, "from": 4.75, "to": 7.0, "gain": -6, "fin": 0.05, "fout": 1.4, "hp": 150, "lp": 3000},
        {"src": "twinkle", "at": 0.1, "gain": -14, "fout": 1.2, "lp": 9000},
    ]),
    # held: a calm cold breeze over a soft low hum; cross-faded end to start so it loops clean
    "ice_aura_hum": (4.0, -14, [
        {"src": "wind_aura", "at": 0.0, "from": 8.0, "to": 12.6, "gain": -4, "lp": 2200, "hp": 120},
        {"src": "forcefield", "at": 0.0, "from": 3.0, "to": 7.6, "gain": -10, "lp": 500},
    ]),
    # each surge: a felt, rounded thump and a soft breath of air
    "ice_aura_pulse": (1.3, -11, [
        {"src": "juno_sub", "at": 0.0, "to": 1.3, "gain": -1, "lp": 160, "fin": 0.015, "fout": 0.7},
        {"src": "whoosh_soft", "at": 0.0, "to": 1.0, "gain": -12, "lp": 900, "fin": 0.05, "fout": 0.6},
    ]),
    # let go: the breeze exhaled and falling, a last faint crystal ping
    "ice_aura_release": (1.6, -10, [
        {"src": "wind_aura", "at": 0.0, "from": 6.0, "to": 7.2, "speed": 0.8, "gain": -8, "lp": 2500, "fin": 0.08, "fout": 1.0},
        {"src": "crystal_ping", "at": 0.05, "to": 1.4, "gain": -16, "speed": 0.9, "fout": 1.0},
    ]),
    # (owner, 2026-12-10: "thêm tiếng ambience nhỏ nhẹ ... trong lãnh địa, nó hơi im ắng quá") inside the domain: a low, still cold air,
    # a faint breeze, and now and then a crystal chiming far off; 24 s, looping clean
    "ice_domain_ambience": (24.0, -6, [
        {"src": "deep_amb", "at": 0.0, "from": 10.0, "to": 34.6, "gain": -3, "lp": 1100, "hp": 40},
        {"src": "wind_aura", "at": 0.0, "from": 1.0, "to": 19.5, "until": 24.6, "gain": -11, "lp": 1600, "hp": 150},
        {"src": "twinkle", "at": 3.0, "gain": -20, "fout": 1.5, "lp": 8000, "pan": -0.3},
        {"src": "crystal_ping", "at": 7.5, "to": 2.0, "gain": -22, "speed": 0.8, "fout": 1.5},
        {"src": "twinkle", "at": 12.0, "gain": -22, "speed": 0.9, "fout": 1.5, "lp": 7000},
        {"src": "crystal_ping", "at": 16.5, "to": 2.0, "gain": -23, "speed": 0.7, "fout": 1.5},
        {"src": "twinkle", "at": 20.5, "gain": -21, "speed": 1.1, "fout": 1.2, "lp": 8000},
    ]),
}

XFADE = 0.5   # seconds the hum's tail is folded over its head


def build(length, clips, loop=False, peak=-1):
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
    return y / max(1e-6, np.abs(y).max()) * 10 ** (peak / 20)


def main(out_dir, preview_dir):
    os.makedirs(preview_dir, exist_ok=True)
    for name, (length, peak, clips) in SOUNDS.items():
        y = build(length, clips, loop=name.endswith(("_hum", "_ambience")), peak=peak)
        wav = os.path.join(preview_dir, name + ".wav")
        write_wav(wav, np.stack([y, y], 1))
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", wav, "-ac", "1", "-c:a", "libvorbis", "-q:a", "6",
                        os.path.join(out_dir, name + ".ogg")], check=True)
        rms = 20 * np.log10(np.sqrt(np.mean(y * y)) + 1e-9)
        print(f"{name}: {len(y) / SR:.2f}s rms {rms:.1f} dBFS")


if __name__ == "__main__":
    main(*sys.argv[1:3])
