"""Lens profile (camera matrix and distortion) from a checkerboard video.

    python -m tools.calib_lens board.mov --out lens_iphone15_slomo.json [--cols 9 --rows 6 --square-mm 25]

Film the printed checkerboard (9 x 6 inner corners, 25 mm squares) in the same
camera mode used for putts (1080p, 240 fps slow motion, 1x lens), tilting and
moving it so it covers the whole frame. The output JSON goes into setup.json
as "intrinsics". One profile per phone model and camera mode.
"""
from __future__ import annotations

import argparse
import json

import cv2
import numpy as np


def calibrate_from_frames(frames, cols=9, rows=6, square_mm=25.0, max_views=40):
    obj = np.zeros((cols * rows, 3), np.float32)
    obj[:, :2] = np.mgrid[0:cols, 0:rows].T.reshape(-1, 2) * square_mm
    objs, imgs, size = [], [], None
    crit = (cv2.TERM_CRITERIA_EPS + cv2.TERM_CRITERIA_MAX_ITER, 30, 1e-3)
    last = None
    for f in frames:
        g = cv2.cvtColor(f, cv2.COLOR_BGR2GRAY) if f.ndim == 3 else f
        size = g.shape[::-1]
        ok, c = cv2.findChessboardCorners(g, (cols, rows), cv2.CALIB_CB_ADAPTIVE_THRESH | cv2.CALIB_CB_NORMALIZE_IMAGE)
        if not ok:
            continue
        c = cv2.cornerSubPix(g, c, (7, 7), (-1, -1), crit).reshape(-1, 1, 2).astype(np.float32)
        if last is not None and np.mean(np.linalg.norm(c - last, axis=2)) < 15:  # skip near-duplicate views
            continue
        last = c
        objs.append(obj)
        imgs.append(c)
        if len(objs) >= max_views:
            break
    if len(objs) < 8:
        raise RuntimeError(f"only {len(objs)} usable checkerboard views; need at least 8")
    flags = cv2.CALIB_FIX_K3 | cv2.CALIB_ZERO_TANGENT_DIST
    rms, K, dist, _, _ = cv2.calibrateCamera(objs, imgs, size, None, None, flags=flags)
    return {"K": K.tolist(), "dist": dist.ravel().tolist(), "image_size": list(size),
            "rms_px": float(rms), "views": len(objs)}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("video")
    ap.add_argument("--out", required=True)
    ap.add_argument("--cols", type=int, default=9)
    ap.add_argument("--rows", type=int, default=6)
    ap.add_argument("--square-mm", type=float, default=25.0)
    ap.add_argument("--step", type=int, default=10, help="use every n-th frame")
    a = ap.parse_args()
    cap = cv2.VideoCapture(a.video)

    def frames():
        k = 0
        while True:
            ok, f = cap.read()
            if not ok:
                return
            if k % a.step == 0:
                yield f
            k += 1

    res = calibrate_from_frames(frames(), a.cols, a.rows, a.square_mm)
    json.dump(res, open(a.out, "w"), indent=2)
    print(json.dumps(res, indent=2))


if __name__ == "__main__":
    main()
