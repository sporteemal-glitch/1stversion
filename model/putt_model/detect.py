"""Ball detection and tracking in the image.

The ball is the only small, white, round object that moves. We use the minimum
of the B, G, R channels as a "whiteness" image (turf green and dark objects are
low in at least one channel, a white ball is high in all three), suppress white
things that never move (markers, shoes, lines), then track the ball from its
resting position at address.
"""
from __future__ import annotations

from dataclasses import dataclass, field

import cv2
import numpy as np

from . import BALL_DIAMETER_MM


def whiteness(frame_bgr):
    return np.min(frame_bgr, axis=2)


@dataclass
class Blob:
    u: float
    v: float
    area: float
    aspect: float


@dataclass
class Track:
    t: list = field(default_factory=list)
    u: list = field(default_factory=list)
    v: list = field(default_factory=list)
    area_ratio: list = field(default_factory=list)
    frame: list = field(default_factory=list)

    def arrays(self):
        return (np.array(self.t), np.array(self.u), np.array(self.v), np.array(self.area_ratio),
                np.array(self.frame))


class BallDetector:
    def __init__(self, bg_white: np.ndarray, calib, mat_level: float, ball_level: float,
                 start_uv: list[np.ndarray], d_px: float):
        self.calib = calib
        self.mat = mat_level
        self.ball = ball_level
        self.d_px = d_px
        self.area0 = np.pi * (d_px / 2) ** 2
        self.thr = mat_level + 0.35 * (ball_level - mat_level)
        static = (bg_white > self.thr).astype(np.uint8)
        static = cv2.dilate(static, np.ones((5, 5), np.uint8))
        for s in start_uv:  # the resting ball itself is allowed
            cv2.circle(static, (int(round(s[0])), int(round(s[1]))), int(d_px), 0, -1)
        self.static = static.astype(bool)

    def blobs(self, white: np.ndarray, roi=None, cropped=False):
        x0 = y0 = 0
        if roi is not None:
            x0, y0, x1, y1 = roi
            if not cropped:
                white = white[y0:y1, x0:x1]
            static = self.static[y0:y1, x0:x1]
        else:
            static = self.static
        m = (white > self.thr) & ~static
        m = m.astype(np.uint8)
        n, lab, stats, cents = cv2.connectedComponentsWithStats(m, connectivity=8)
        out = []
        for i in range(1, n):
            a = stats[i, cv2.CC_STAT_AREA]
            if a < 0.2 * self.area0 or a > 4.0 * self.area0:
                continue
            x, y, w, h = stats[i, :4]
            pad = 2
            xa, ya = max(x - pad, 0), max(y - pad, 0)
            xb, yb = min(x + w + pad, white.shape[1]), min(y + h + pad, white.shape[0])
            patch = white[ya:yb, xa:xb].astype(np.float32)
            labp = lab[ya:yb, xa:xb]
            near = cv2.dilate((labp == i).astype(np.uint8), np.ones((3, 3), np.uint8)).astype(bool)
            wgt = np.clip((patch - self.mat) / max(self.ball - self.mat, 1.0), 0, 1) * near
            s = wgt.sum()
            if s <= 0:
                continue
            yy, xx = np.mgrid[ya:yb, xa:xb]
            cu = float((wgt * xx).sum() / s) + x0
            cv = float((wgt * yy).sum() / s) + y0
            aspect = max(w, h) / max(min(w, h), 1)
            out.append(Blob(cu, cv, float(s), float(aspect)))
        return out


def find_resting_balls(bg_white, mat_level, d_px_guess, exclude_mask=None):
    """Bright, round, ball-sized blobs in the still background (candidate address positions)."""
    thr = mat_level + 0.5 * (255 - mat_level)
    m = (bg_white > thr).astype(np.uint8)
    if exclude_mask is not None:
        m[exclude_mask] = 0
    n, lab, stats, cents = cv2.connectedComponentsWithStats(m, connectivity=8)
    a0 = np.pi * (d_px_guess / 2) ** 2
    cands = []
    for i in range(1, n):
        a = stats[i, cv2.CC_STAT_AREA]
        x, y, w, h = stats[i, :4]
        if not (0.25 * a0 <= a <= 2.5 * a0):
            continue
        if max(w, h) / max(min(w, h), 1) > 1.6:
            continue
        fill = a / (w * h)
        if fill < 0.55:
            continue
        patch = bg_white[y:y + h, x:x + w]
        cands.append((np.array(cents[i]), float(np.percentile(patch[lab[y:y + h, x:x + w] == i], 60))))
    return cands


def track_ball(frames_iter, times, detector: BallDetector, start_uv: np.ndarray, max_lost_s=0.25,
               vmax_mps=5.0):
    """Follow the ball from its address position through every frame.

    Only full-size blobs move the track state; partial blobs (ball half hidden by the
    putter or hands) are recorded but flagged by their small area ratio. While the ball
    is not seen the search window grows at the fastest plausible putt speed.
    """
    tr = Track()
    pos = np.array(start_uv, float)
    vel = np.zeros(2)
    last_t = None
    lost_since = None
    d = detector.d_px
    vmax_px = vmax_mps * 1000.0 * d / BALL_DIAMETER_MM
    H = W = None
    for k, frame in frames_iter:
        t = times[k]
        H, W = frame.shape[:2]
        dt = 0.0 if last_t is None else t - last_t
        pred = pos + vel * dt
        speed = np.linalg.norm(vel)
        gate = 0.6 * d + 0.6 * speed * max(dt, 1e-3) + 3
        if lost_since is not None or (dt > 1.5 / 240 and last_t is not None):
            gate = max(gate, 0.6 * d + 3 + vmax_px * dt)
        r = int(gate + d * 1.5)
        roi = (max(int(pred[0]) - r, 0), max(int(pred[1]) - r, 0), min(int(pred[0]) + r, W), min(int(pred[1]) + r, H))
        if roi[2] <= roi[0] or roi[3] <= roi[1]:
            break
        white = whiteness(frame[roi[1]:roi[3], roi[0]:roi[2]])
        bl = detector.blobs(white, roi, cropped=True)
        full, part = None, None
        for b in bl:
            dd = np.hypot(b.u - pred[0], b.v - pred[1])
            if dd >= gate:
                continue
            ratio = b.area / detector.area0
            if 0.6 < ratio < 1.6:
                if full is None or dd < full[1]:
                    full = (b, dd)
            elif part is None or dd < part[1]:
                part = (b, dd)
        if full is None:
            if part is not None:  # keep the observation, do not steer by it
                b = part[0]
                tr.t.append(t); tr.u.append(b.u); tr.v.append(b.v)
                tr.area_ratio.append(b.area / detector.area0); tr.frame.append(k)
            if lost_since is None:
                lost_since = t
            if t - lost_since > max_lost_s:
                break
            continue
        lost_since = None
        best = full[0]
        newp = np.array([best.u, best.v])
        if last_t is not None and t > last_t:
            inst = (newp - pos) / (t - last_t)
            vel = 0.5 * vel + 0.5 * inst if np.linalg.norm(vel) > 0 else inst
            if np.linalg.norm(inst) * (t - last_t) < 0.15:  # still: do not let jitter build velocity
                vel *= 0.5
        pos = newp
        last_t = t
        tr.t.append(t)
        tr.u.append(best.u)
        tr.v.append(best.v)
        tr.area_ratio.append(best.area / detector.area0)
        tr.frame.append(k)
    return tr, (W, H)
