#!/usr/bin/env python3
"""Checks the processed recordings for things a listener would not want: sudden loud events, long silences, clipping, a level that wanders.
Usage: python3 tools/ambient/check_ambient.py [ambient dir]"""
import glob, os, subprocess, sys
import numpy as np
D = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "..", "..", "ambient")
def load(p):
    r = subprocess.run(["ffmpeg", "-v", "error", "-i", p, "-f", "f32le", "-ac", "1", "-ar", "22050", "-"], capture_output=True)
    return np.frombuffer(r.stdout, dtype="<f4"), 22050
bad = 0
for p in sorted(glob.glob(os.path.join(D, "*", "*.ogg"))):
    x, sr = load(p)
    win = sr // 2
    n = len(x) // win
    rms = np.sqrt((x[:n * win].reshape(n, win) ** 2).mean(1)) + 1e-9
    db = 20 * np.log10(rms)
    med = np.median(db)
    spikes = int((db > med + 12).sum())           # half-seconds 12 dB louder than the typical level: a door, a car, a shout
    quiet = int((db < med - 18).sum())            # near silence
    peak = float(np.abs(x).max())
    spread = float(np.percentile(db, 95) - np.percentile(db, 5))
    flag = []
    if spikes > max(2, n * 0.01): flag.append("LOUD EVENTS")
    if quiet > max(4, n * 0.03): flag.append("QUIET GAPS")
    if peak > 0.98: flag.append("CLIPS")
    if spread > 16: flag.append("LEVEL WANDERS")
    if flag: bad += 1
    print("%-22s %4.0fs median %6.1f dBFS  peak %.2f  spread %4.1f dB  spikes %d quiet %d  %s" % (os.path.relpath(p, D), len(x) / sr, med, peak, spread, spikes, quiet, " ".join(flag)))
print("flagged files:", bad)
