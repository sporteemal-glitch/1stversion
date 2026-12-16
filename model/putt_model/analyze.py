"""One putt video -> measured metrics (JSON).

    python -m putt_model.analyze VIDEO --setup setup.json [--out result.json]
                                 [--overlay overlay.mp4] [--capture-fps 240]

Steps: time axis check -> marker calibration -> background and address ball ->
ball tracking -> image -> mat conversion -> metrics.
"""
from __future__ import annotations

import argparse
import json
import sys

import cv2
import numpy as np

from . import BALL_DIAMETER_MM, BALL_RADIUS_MM, __version__
from .calib import calibrate
from .detect import BallDetector, find_resting_balls, track_ball, whiteness
from .metrics import compute
from .video import check_timing, probe

STILL_S = 0.30        # head of the video used for calibration and background
GOOD_AREA = (0.6, 1.6)  # blob area / nominal ball area accepted as a clean detection


def _frames(path, start=0, stop=None, step=1):
    cap = cv2.VideoCapture(path)
    if not cap.isOpened():
        raise RuntimeError(f"cannot open {path}")
    k = 0
    try:
        while True:
            ok, f = cap.read()
            if not ok or (stop is not None and k >= stop):
                break
            if k >= start and (k - start) % step == 0:
                yield k, f
            k += 1
    finally:
        cap.release()


def _marker_mask(calib, shape, pad_px=12):
    m = np.zeros(shape, np.uint8)
    for c in (calib.marker_corners_px or {}).values():
        cv2.fillConvexPoly(m, np.round(c).astype(np.int32), 1)
    m = cv2.dilate(m, np.ones((2 * pad_px + 1, 2 * pad_px + 1), np.uint8))
    return m.astype(bool)


def analyze(video: str, setup: dict, capture_fps: float | None = None, min_fps: float = 100.0,
            calib_video: str | None = None):
    """calib_video: a clip from the same fixed setup with all markers visible (e.g. an empty-mat clip).
    Use it when the golfer may cover a marker during the putt clips."""
    ts, fps_nom, W, H = probe(video)
    t, timing = check_timing(ts, fps_nom, capture_fps=capture_fps, min_fps=min_fps)
    result = {"version": __version__, "video": {"width": W, "height": H, "frames": len(ts)},
              "timing": timing.to_dict()}
    if not timing.ok:
        result["status"] = "bad_timing"
        return result, None

    n_still = max(int(STILL_S / max(np.median(np.diff(t)), 1e-6)), 10)
    still = [f for _, f in _frames(video, 0, n_still, 2)]
    cal_frames = [f for _, f in _frames(calib_video, 0, 60, 3)] if calib_video else still
    calib = calibrate(cal_frames, setup, (W, H))
    result["calibration"] = calib.to_dict()
    result["calibration"]["source"] = "calib_video" if calib_video else "putt_video"

    bg_white = np.median(np.stack([whiteness(f) for f in still]), axis=0).astype(np.uint8)
    mat_level = float(np.median(bg_white))
    mmpp = calib.mm_per_px((W / 2, H / 2))
    d_px = BALL_DIAMETER_MM / mmpp
    cands = find_resting_balls(bg_white, mat_level, d_px, exclude_mask=_marker_mask(calib, bg_white.shape))
    result["address_candidates"] = len(cands)
    if not cands:
        result["status"] = "no_ball"
        return result, None
    starts = [c for c, _ in cands]
    ball_level = float(np.median([b for _, b in cands]))
    det = BallDetector(bg_white, calib, mat_level, ball_level, starts, d_px)

    best = None
    for s in starts:
        tr, _ = track_ball(_frames(video), t, det, s)
        tt, u, v, ar, fr = tr.arrays()
        if len(tt) < 2:
            continue
        span = float(np.max(np.hypot(u - u[0], v - v[0])))
        if best is None or span > best[0]:
            best = (span, tt, u, v, ar, fr)
    if best is None:
        result["status"] = "no_ball"
        return result, None
    _, tt, u, v, ar, fr = best
    last_frame = int(fr[-1])
    end_reason = "lost" if last_frame < len(t) - 1 - int(0.2 / np.median(np.diff(t))) else "end"
    xy = calib.px_to_mat(np.c_[u, v], z_mm=BALL_RADIUS_MM)
    good = (ar > GOOD_AREA[0]) & (ar < GOOD_AREA[1])
    status, m, extras = compute(tt, xy, good, setup["hole_mm"], end_reason=end_reason)
    result["status"] = status
    result["metrics"] = m
    result["quality"] = {"tracked_frames": int(len(tt)), "good_fraction": float(good.mean()),
                         "ball_px": float(d_px), "mm_per_px": float(mmpp), "end_reason": end_reason}
    track = {"t": tt, "u": u, "v": v, "xy": xy, "good": good, "frame": fr, "extras": extras}
    return result, track


def write_overlay(video, track, calib_hole_px, out_path, fps_out=30.0, slow=8):
    """Annotated replay: ball path so far, played back `slow` x slower than real time."""
    cap = cv2.VideoCapture(video)
    W, H = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH)), int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT))
    cap.release()
    vw = cv2.VideoWriter(out_path, cv2.VideoWriter_fourcc(*"mp4v"), fps_out, (W, H))
    fr = track["frame"]
    pts = np.c_[track["u"], track["v"]]
    for k, f in _frames(video):
        n = int(np.searchsorted(fr, k, side="right"))
        if n >= 2:
            cv2.polylines(f, [np.round(pts[:n]).astype(np.int32)], False, (0, 140, 255), 2, cv2.LINE_AA)
        if n >= 1:
            cv2.circle(f, tuple(np.round(pts[n - 1]).astype(int)), 6, (0, 0, 255), 2, cv2.LINE_AA)
        if calib_hole_px is not None:
            cv2.drawMarker(f, tuple(np.round(calib_hole_px).astype(int)), (255, 255, 0), cv2.MARKER_CROSS, 24, 2)
        vw.write(f)
    vw.release()


def _jsonable(o):
    if isinstance(o, dict):
        return {k: _jsonable(v) for k, v in o.items()}
    if isinstance(o, (list, tuple)):
        return [_jsonable(v) for v in o]
    if isinstance(o, np.generic):
        return o.item()
    if isinstance(o, np.ndarray):
        return o.tolist()
    return o


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("video")
    ap.add_argument("--setup", required=True, help="JSON: markers, hole_mm, optional camera_height_mm/intrinsics")
    ap.add_argument("--out")
    ap.add_argument("--overlay")
    ap.add_argument("--capture-fps", type=float, help="real capture rate when the file is a slowed-down export")
    ap.add_argument("--track-csv", help="write per-frame track (t, u, v, x, y, good)")
    ap.add_argument("--calib-video", help="clip of the same setup with all 4 markers visible; used for calibration")
    a = ap.parse_args(argv)
    setup = json.load(open(a.setup))
    res, track = analyze(a.video, setup, capture_fps=a.capture_fps, calib_video=a.calib_video)
    if track is not None and a.track_csv:
        np.savetxt(a.track_csv, np.c_[track["t"], track["u"], track["v"], track["xy"], track["good"]],
                   delimiter=",", header="t,u,v,x_mm,y_mm,good", comments="", fmt="%.6f")
    if track is not None and a.overlay:
        from .calib import calibrate as _c  # noqa: F401  (calibration already done; reuse stored hole)
        still = [f for _, f in _frames(a.calib_video or a.video, 0, 40, 2)]
        cal = calibrate(still, setup, (res["video"]["width"], res["video"]["height"]))
        hole_px = cal.mat_to_px(np.array(setup["hole_mm"], float))[0]
        write_overlay(a.video, track, hole_px, a.overlay)
    txt = json.dumps(_jsonable(res), indent=2, ensure_ascii=False)
    if a.out:
        open(a.out, "w").write(txt)
    print(txt)
    return 0 if res.get("status") in ("stopped", "holed") else 2


if __name__ == "__main__":
    sys.exit(main())
