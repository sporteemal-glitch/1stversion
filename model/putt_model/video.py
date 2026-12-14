"""Frame timing and quality checks.

The pipeline never trusts the nominal frame rate: it reads every frame's
timestamp, measures the real rate, and flags dropped or duplicated frames.
For slow-motion files whose timeline was stretched for playback, pass the true
capture rate (capture_fps) and timestamps are rescaled to capture time.
"""
from __future__ import annotations

import json
import subprocess
from dataclasses import asdict, dataclass

import numpy as np


@dataclass
class TimingReport:
    n_frames: int
    fps_nominal: float
    fps_measured: float
    time_scale: float
    dropped_frames: int
    duplicate_frames: int
    max_gap_ms: float
    ok: bool
    message: str

    def to_dict(self):
        return asdict(self)


def _ratio(s: str) -> float:
    try:
        a, b = s.split("/")
        return float(a) / float(b) if float(b) else float("nan")
    except Exception:
        return float("nan")


def probe(path: str):
    """Return (timestamps_s, nominal_fps, width, height) using ffprobe."""
    st = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
                         "stream=width,height,r_frame_rate,avg_frame_rate", "-of", "json", path],
                        capture_output=True, text=True, check=True)
    s = json.loads(st.stdout)["streams"][0]
    fr = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
                         "frame=best_effort_timestamp_time,pts_time", "-of", "json", path],
                        capture_output=True, text=True, check=True)
    ts = []
    for f in json.loads(fr.stdout).get("frames", []):
        v = f.get("best_effort_timestamp_time", f.get("pts_time"))
        ts.append(float(v) if v not in (None, "N/A") else np.nan)
    ts = np.array(ts, float)
    if np.isnan(ts).any():  # fill missing with nominal spacing
        nom = _ratio(s.get("avg_frame_rate", "0/1"))
        idx = np.arange(len(ts))
        good = ~np.isnan(ts)
        ts = np.interp(idx, idx[good], ts[good]) if good.sum() > 1 else idx / nom
    return ts - ts[0], _ratio(s.get("r_frame_rate", "0/1")), int(s["width"]), int(s["height"])


def check_timing(ts: np.ndarray, fps_nominal: float, capture_fps: float | None = None,
                 min_fps: float = 100.0):
    """Validate the time axis; returns (capture-time stamps, TimingReport)."""
    dt = np.diff(ts)
    med = float(np.median(dt)) if len(dt) else float("nan")
    fps_measured = 1.0 / med if med > 0 else float("nan")
    scale = 1.0
    if capture_fps:
        scale = fps_measured / capture_fps
    t = ts * scale
    dtc = np.diff(t)
    medc = float(np.median(dtc)) if len(dtc) else float("nan")
    dropped = int(np.sum(np.round(dtc / medc) - 1)) if len(dtc) else 0
    dup = int(np.sum(dtc < 0.25 * medc)) if len(dtc) else 0
    max_gap = float(dtc.max() * 1000) if len(dtc) else 0.0
    fps_c = 1.0 / medc if medc > 0 else float("nan")
    msgs = []
    ok = True
    if fps_c < min_fps:
        ok = False
        msgs.append(f"capture rate {fps_c:.0f} fps is below {min_fps:.0f} fps")
    if dropped > 0:
        msgs.append(f"{dropped} dropped frame(s), longest gap {max_gap:.1f} ms")
    if dup > 0:
        msgs.append(f"{dup} duplicated frame(s)")
    rep = TimingReport(n_frames=len(ts), fps_nominal=fps_nominal, fps_measured=fps_c, time_scale=scale,
                       dropped_frames=max(dropped, 0), duplicate_frames=dup, max_gap_ms=max_gap, ok=ok,
                       message="; ".join(msgs) or "ok")
    return t, rep
