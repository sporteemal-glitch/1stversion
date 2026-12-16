"""One long recording with several putts -> per-putt metrics (JSON).

    python -m putt_model.session VIDEO --setup setup.json [--out session.json]
                                 [--capture-fps 240]

How it works (no manual editing needed):
1. Find the "setup" stretch: the phone is mounted and all four markers stay still for
   at least 1 s (the person steps off the mat after mounting). Calibration and the
   empty-mat background come from this stretch. Frames from before mounting or after
   dismounting (markers moved) are ignored.
2. Coarse pass (~30 samples/s): find balls resting on the mat and note when each
   resting ball goes away.
3. Fine pass (every frame, one sequential decode): from each such moment, track the
   ball as in a single-putt clip. A departure counts as a putt only when the ball
   rolls towards the hole like a putt (picked-up balls and hidden balls are dropped).
Putts are numbered in time order, which is the order in the Quintic session.
"""
from __future__ import annotations

import argparse
import json
import sys

import cv2
import numpy as np

from . import BALL_DIAMETER_MM, BALL_RADIUS_MM, __version__
from .analyze import GOOD_AREA, _jsonable, _marker_mask
from .calib import calibrate, detect_markers
from .detect import BallDetector, find_resting_balls, track_ball, whiteness
from .metrics import compute
from .video import check_timing, probe

MARKER_SAMPLE_S = 0.25   # marker check interval when looking for the still setup stretch
SETUP_MIN_S = 1.0        # markers must stay put this long
MARKER_TOL_PX = 3.0      # "same place" for a marker centre
MARKER_MOVED_PX = 8.0    # a visible marker this far off means the phone moved
COARSE_HZ = 30.0         # resting-ball scan rate
REST_MIN_S = 0.4         # a ball must rest this long to be a putt candidate
REST_GAP_S = 0.25        # not seen this long -> the resting ball has gone
PRE_S = 0.6              # fine tracking starts this long before the ball was last seen resting
MAX_PUTT_S = 10.0
OK_STATUS = ("stopped", "holed", "out_of_view", "moving_at_end")


class _SeqReader:
    """Decode the file once, front to back, handing out frame ranges in order."""

    def __init__(self, path):
        self.cap = cv2.VideoCapture(path)
        if not self.cap.isOpened():
            raise RuntimeError(f"cannot open {path}")
        self.k = 0

    def frames(self, k0, k1, step=1):
        while self.k < k0:
            if not self.cap.grab():
                return
            self.k += 1
        while self.k < k1:
            if (self.k - k0) % step:
                if not self.cap.grab():
                    return
                self.k += 1
                continue
            ok, f = self.cap.read()
            if not ok:
                return
            k = self.k
            self.k += 1
            yield k, f

    def close(self):
        self.cap.release()


def _centres(found):
    return {i: c.mean(axis=0) for i, c in found.items()}


def find_setup(video, t, ids):
    """Longest stretch where all markers are visible and still. Returns dict or None."""
    dt = float(np.median(np.diff(t)))
    step = max(int(round(MARKER_SAMPLE_S / dt)), 1)
    rd = _SeqReader(video)
    samples = []  # (k, {id: centre})
    for k, f in rd.frames(0, len(t), step):
        found, _ = detect_markers([f])
        samples.append((k, _centres(found)))
    rd.close()
    best, cur = None, []
    for k, c in samples:
        full = all(i in c for i in ids)
        if full and cur and all(np.linalg.norm(c[i] - cur[0][1][i]) <= MARKER_TOL_PX for i in ids):
            cur.append((k, c))
        else:
            if cur and (best is None or len(cur) > len(best)):
                best = cur
            cur = [(k, c)] if full else []
    if cur and (best is None or len(cur) > len(best)):
        best = cur
    if not best or t[best[-1][0]] - t[best[0][0]] < SETUP_MIN_S:
        return None
    ref = {i: np.median([c[i] for _, c in best], axis=0) for i in ids}
    # extend to the whole stretch where no visible marker contradicts the reference
    k_first, k_last = best[0][0], best[-1][0]
    idx = [k for k, _ in samples]
    pos = {k: n for n, (k, _) in enumerate(samples)}

    def moved(c):
        return any(np.linalg.norm(c[i] - ref[i]) > MARKER_MOVED_PX for i in c if i in ref)

    lo = pos[k_first]
    while lo > 0 and not moved(samples[lo - 1][1]):
        lo -= 1
    hi = pos[k_last]
    while hi < len(samples) - 1 and not moved(samples[hi + 1][1]):
        hi += 1
    return {"k_setup": (k_first, k_last + 1), "k_valid": (idx[lo], min(idx[hi] + step, len(t))),
            "step": step, "ref": ref}


def _rest_events(video, t, k_valid, bg_static, mat_level, d_px):
    """Times and places where a resting ball stops being seen."""
    dt = float(np.median(np.diff(t)))
    step = max(int(round(1.0 / (COARSE_HZ * dt))), 1)
    rd = _SeqReader(video)
    live, events = [], []  # live: dict(pos, first, last, level)
    for k, f in rd.frames(k_valid[0], k_valid[1], step):
        tk = t[k]
        w = whiteness(f)
        for c, lvl in find_resting_balls(w, mat_level, d_px, exclude_mask=bg_static):
            for b in live:
                if np.linalg.norm(b["pos"] - c) < 0.35 * d_px:
                    b["last"], b["k_last"], b["level"] = tk, k, max(b["level"], lvl)
                    break
            else:
                live.append({"pos": np.array(c, float), "first": tk, "last": tk, "k_last": k, "level": lvl})
        keep = []
        for b in live:
            if tk - b["last"] > REST_GAP_S:
                if b["last"] - b["first"] >= REST_MIN_S:
                    events.append(b)
            else:
                keep.append(b)
        live = keep
    rd.close()
    events += [b for b in live if b["last"] - b["first"] >= REST_MIN_S]  # still resting at the end
    return sorted(events, key=lambda b: b["last"])


def analyze_session(video: str, setup: dict, capture_fps: float | None = None, min_fps: float = 100.0):
    ts, fps_nom, W, H = probe(video)
    t, timing = check_timing(ts, fps_nom, capture_fps=capture_fps, min_fps=min_fps)
    out = {"version": __version__, "video": {"width": W, "height": H, "frames": len(ts),
                                             "duration_s": float(t[-1])}, "timing": timing.to_dict()}
    if not timing.ok:
        out["status"] = "bad_timing"
        return out
    ids = sorted(m["id"] for m in setup["markers"])
    st = find_setup(video, t, ids)
    if st is None:
        out["status"] = "no_still_setup"
        out["message"] = "no stretch of >= 1 s with all markers visible and still"
        return out
    k0, k1 = st["k_setup"]
    n_bg = min(40, k1 - k0)
    rd = _SeqReader(video)
    setup_frames = [f for _, f in rd.frames(k0, k1, max((k1 - k0) // n_bg, 1))]
    rd.close()
    calib = calibrate(setup_frames, setup, (W, H))
    bg_white = np.median(np.stack([whiteness(f) for f in setup_frames]), axis=0).astype(np.uint8)
    mat_level = float(np.median(bg_white))
    mmpp = calib.mm_per_px((W / 2, H / 2))
    d_px = BALL_DIAMETER_MM / mmpp
    thr = mat_level + 0.5 * (255 - mat_level)
    static = cv2.dilate((bg_white > thr).astype(np.uint8), np.ones((7, 7), np.uint8)).astype(bool)
    static |= _marker_mask(calib, bg_white.shape)
    out["calibration"] = calib.to_dict()
    out["setup_stretch_s"] = [float(t[k0]), float(t[k1 - 1])]
    out["analysed_range_s"] = [float(t[st["k_valid"][0]]), float(t[st["k_valid"][1] - 1])]
    out["quality"] = {"ball_px": float(d_px), "mm_per_px": float(mmpp)}

    events = _rest_events(video, t, st["k_valid"], static, mat_level, d_px)
    hole = np.array(setup["hole_mm"], float)
    dt = float(np.median(np.diff(t)))
    starts = [max(int(np.searchsorted(t, b["last"] - PRE_S)), st["k_valid"][0]) for b in events]
    putts, rejected = [], []
    rd = _SeqReader(video)
    for n, b in enumerate(events):
        ka = starts[n]
        kb = min(int(np.searchsorted(t, b["last"] + MAX_PUTT_S)), st["k_valid"][1])
        if n + 1 < len(events):
            kb = min(kb, starts[n + 1])
        if kb - ka < int(0.3 / dt) or ka < rd.k:
            rejected.append({"t_s": float(b["last"]), "reason": "overlap"})
            continue
        start_xy = calib.px_to_mat(b["pos"][None], z_mm=BALL_RADIUS_MM)[0]
        if np.linalg.norm(hole - start_xy) < 300:
            rejected.append({"t_s": float(b["last"]), "reason": "ball at the hole"})
            continue
        det = BallDetector(bg_white, calib, mat_level, b["level"], [b["pos"]], d_px)
        tr, _ = track_ball(rd.frames(ka, kb), t, det, b["pos"])
        tt, u, v, ar, fr = tr.arrays()
        if len(tt) < 5:
            rejected.append({"t_s": float(b["last"]), "reason": "not tracked"})
            continue
        xy = calib.px_to_mat(np.c_[u, v], z_mm=BALL_RADIUS_MM)
        disp = xy[-1] - xy[0]
        span = float(np.max(np.linalg.norm(xy - xy[0], axis=1)))
        to_hole = hole - xy[0]
        ang = np.degrees(np.arccos(np.clip(disp @ to_hole / (np.linalg.norm(disp) * np.linalg.norm(to_hole) + 1e-9), -1, 1)))
        if span < 150 or ang > 25:
            rejected.append({"t_s": float(b["last"]), "reason": f"not a putt (moved {span:.0f} mm, {ang:.0f} deg off the hole line)"})
            continue
        end_reason = "lost" if fr[-1] < kb - 1 - int(0.2 / dt) else "end"
        good = (ar > GOOD_AREA[0]) & (ar < GOOD_AREA[1])
        status, m, _ = compute(tt, xy, good, setup["hole_mm"], end_reason=end_reason)
        if status not in OK_STATUS:
            rejected.append({"t_s": float(b["last"]), "reason": status})
            continue
        putts.append({"putt": len(putts) + 1, "t_impact_s": float(m.get("t_impact_s", b["last"])),
                      "video_time_s": float(t[ka] + PRE_S), "start_mm": start_xy.tolist(),
                      "status": status, "metrics": m,
                      "quality": {"tracked_frames": int(len(tt)), "good_fraction": float(good.mean())}})
    rd.close()
    out["status"] = "ok" if putts else "no_putts"
    out["n_putts"] = len(putts)
    out["putts"] = putts
    out["rejected_events"] = rejected
    return out


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("video")
    ap.add_argument("--setup", required=True)
    ap.add_argument("--out")
    ap.add_argument("--capture-fps", type=float)
    a = ap.parse_args(argv)
    res = analyze_session(a.video, json.load(open(a.setup)), capture_fps=a.capture_fps)
    txt = json.dumps(_jsonable(res), indent=2, ensure_ascii=False)
    if a.out:
        open(a.out, "w").write(txt)
    print(txt)
    return 0 if res.get("status") == "ok" else 2


if __name__ == "__main__":
    sys.exit(main())
