"""Cut-and-paste sound timeline for a QA video (like tracks in a video editor).

    python tools/ice-sfx/mix.py tools/ice-sfx/cues.json build/ice-domain-r165.mp4 build/sfx

cues.json: {"fps": 20, "length": <seconds>, "sources": {alias: path}, "clips": [ ... ]}
A clip: {"name", "src" (alias or path), "at" (tick = video frame), "from"/"to" (seconds in the source),
         "gain" (dB, after the source is normalised to a 0 dB peak), "fin"/"fout" (fade seconds),
         "speed" (tape speed: 0.8 = slower and lower), "rev" (reverse), "lp"/"hp" (filter Hz),
         "pan" (-1 left .. 1 right), "until" (tick: loop the piece until then), "mute"}
Writes <out>/mix.wav, <out>/stems/NN_name.wav (each the full length, placed from 0:00, so they line up
when dropped at the start of an editor timeline next to the video) and <out>/<video name>-sfx.mp4.
"""
import json, os, subprocess, sys
import numpy as np

SR = 48000


def decode(path, c):
    af = []
    if c.get("rev"): af.append("areverse")
    sp = c.get("speed", 1.0)
    if sp != 1.0: af += [f"aresample={SR}", f"asetrate={int(SR * sp)}", f"aresample={SR}"]   # resample first: asetrate relabels the source rate
    if c.get("hp"): af.append(f"highpass=f={c['hp']}")
    if c.get("lp"): af.append(f"lowpass=f={c['lp']}")
    cmd = ["ffmpeg", "-v", "error"]
    if c.get("from"): cmd += ["-ss", str(c["from"])]
    if c.get("to") is not None: cmd += ["-to", str(c["to"])]
    cmd += ["-i", path, "-ac", "2", "-ar", str(SR)]
    if af: cmd += ["-af", ",".join(af)]
    cmd += ["-f", "f32le", "-"]
    x = np.frombuffer(subprocess.run(cmd, capture_output=True, check=True).stdout, np.float32)
    return x.reshape(-1, 2).copy()


def render(c, path, fps, n):
    x = decode(path, c)
    if not len(x): raise SystemExit(f"empty clip: {c['name']}")
    x /= max(1e-6, np.abs(x).max())
    start = int(round(c["at"] / fps * SR))
    if c.get("until") is not None:   # loop the piece to fill [at, until)
        want = int(round((c["until"] - c["at"]) / fps * SR))
        x = np.tile(x, (want // len(x) + 1, 1))[:want]
    k = len(x)
    env = np.ones(k, np.float32)
    fi, fo = int(c.get("fin", 0) * SR), int(c.get("fout", 0.02) * SR)
    if fi: env[:fi] *= np.linspace(0, 1, fi) ** 2
    if fo: env[-fo:] *= np.linspace(1, 0, min(fo, k)) ** 2
    x *= env[:, None] * 10 ** (c.get("gain", 0) / 20)
    pan = c.get("pan", 0.0)
    x[:, 0] *= np.sqrt((1 - pan) / 2) * np.sqrt(2)
    x[:, 1] *= np.sqrt((1 + pan) / 2) * np.sqrt(2)
    out = np.zeros((n, 2), np.float32)
    s0, s1 = max(0, start), min(n, start + k)
    if s1 > s0: out[s0:s1] = x[s0 - start:s1 - start]
    return out


def write_wav(path, x):
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(SR), "-ac", "2", "-i", "-",
                    *(["-c:a", "pcm_s16le"] if path.endswith(".wav") else ["-sample_fmt", "s16"]), path], input=np.clip(x, -1, 1).astype(np.float32).tobytes(), check=True)


def main(cues_path, video, out):
    cues = json.load(open(cues_path, encoding="utf-8"))
    fps, n = cues.get("fps", 20), int(cues["length"] * SR)
    os.makedirs(os.path.join(out, "stems"), exist_ok=True)
    for f in os.listdir(os.path.join(out, "stems")): os.remove(os.path.join(out, "stems", f))
    mix = np.zeros((n, 2), np.float32)
    for i, c in enumerate(cues["clips"]):
        if c.get("mute"): continue
        src = cues["sources"].get(c["src"], c["src"])
        y = render(c, os.path.expanduser(src), fps, n)
        write_wav(os.path.join(out, "stems", f"{i:02d}_{c['name']}.flac"), y)
        mix += y
    peak = np.abs(mix).max()
    # soft ceiling at -1 dBFS: tanh past the knee, so peaks round off instead of clipping
    ceil = 10 ** (-1 / 20)
    mix = np.where(np.abs(mix) > 0.7 * ceil, np.sign(mix) * (0.7 * ceil + 0.3 * ceil * np.tanh((np.abs(mix) - 0.7 * ceil) / (0.3 * ceil))), mix)
    write_wav(os.path.join(out, "mix.wav"), mix)
    base = os.path.splitext(os.path.basename(video))[0]
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", video, "-i", os.path.join(out, "mix.wav"), "-map", "0:v", "-map", "1:a",
                    "-c:v", "copy", "-c:a", "aac", "-b:a", "256k", "-shortest", os.path.join(out, f"{base}-sfx.mp4")], check=True)
    print(f"clips {sum(1 for c in cues['clips'] if not c.get('mute'))}, raw peak {20 * np.log10(peak + 1e-9):.1f} dBFS -> {out}")


if __name__ == "__main__":
    main(*sys.argv[1:4])
