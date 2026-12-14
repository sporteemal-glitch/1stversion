"""Synthetic overhead putting video with exact ground truth.

Renders a straight-down phone camera over an artificial-turf mat with four ArUco
markers and a hole. The ball follows a skid -> roll model; a putter strikes it.
Blur (finite exposure), sensor noise, 120 Hz light flicker and H.264 encoding
are applied so the measurement pipeline sees realistic degradations.

Usage:
  python -m synth.generate --out data/synth/p01 --distance 2.0 --direction 0.8
"""
from __future__ import annotations

import argparse
import json
import subprocess
from dataclasses import asdict, dataclass, field
from pathlib import Path

import cv2
import numpy as np

from putt_model import BALL_RADIUS_MM, HOLE_DIAMETER_MM
from putt_model.geometry import Camera

G = 9806.65  # mm/s^2
TEX_RES = 1.0  # mm per texture pixel


@dataclass
class SynthParams:
    distance_mm: float = 2000.0       # start -> hole distance
    direction_deg: float = 0.0        # start line vs target line, + = right of target
    speed_factor: float = 1.10        # 1.0 = would stop exactly at the hole centre (approx)
    roll_decel: float = 600.0         # mm/s^2 rolling deceleration (green speed)
    skid_mu: float = 0.20             # sliding friction during skid
    spin0_ratio: float = 0.0          # initial omega*r / v0 (0 = no spin, + = topspin)
    fps: float = 240.0
    exposure_s: float = 1 / 1000
    size: tuple = (1920, 1080)
    cam_height_mm: float = 2300.0
    f_px: float = 1380.0
    tilt_deg: tuple = (0.6, -0.4)
    yaw_deg: float = 0.8
    k1: float = -0.02
    noise_sigma: float = 2.5
    flicker: float = 0.03
    crf: int = 20
    pre_s: float = 0.8
    post_s: float = 0.5
    occlude_after_impact_frames: int = 3   # dark occluder over ball (hands/shaft)
    white_shoe: bool = True
    seed: int = 0
    start_xy: tuple = field(default=None)  # computed
    hole_xy: tuple = field(default=None)


def make_markers(params: SynthParams):
    """Four 100 mm markers around the putting strip. Start at x=0, hole at x=distance."""
    L = params.distance_mm
    xs = (-350.0, L + 350.0)
    ys = (-650.0, 650.0)
    ids = [0, 1, 2, 3]
    centers = [(xs[0], ys[0]), (xs[1], ys[0]), (xs[1], ys[1]), (xs[0], ys[1])]
    return [{"id": i, "center_mm": [c[0], c[1]], "size_mm": 100.0} for i, c in zip(ids, centers)]


def ball_trajectory(p: SynthParams, t: np.ndarray):
    """Ball centre (x, y) in mm and speed for times t (s); t=0 is impact.

    Skid: v decreases at mu*g while spin increases until v = r*omega, then roll at
    constant deceleration. Ball drops if it crosses the hole slower than ~1.3 m/s.
    """
    a_s = p.skid_mu * G
    # rolling-phase deceleration and target speed so that ball stops near hole*speed_factor
    target_dist = p.distance_mm * p.speed_factor
    # Solve v0 numerically for the total distance.
    def total_dist(v0):
        v_roll = (5 / 7) * v0 + (2 / 7) * p.spin0_ratio * v0
        v_roll = min(v_roll, v0)
        ts = (v0 - v_roll) / a_s
        ds = v0 * ts - 0.5 * a_s * ts ** 2
        return ds + v_roll ** 2 / (2 * p.roll_decel)

    lo, hi = 100.0, 8000.0
    for _ in range(80):
        mid = 0.5 * (lo + hi)
        lo, hi = (mid, hi) if total_dist(mid) < target_dist else (lo, mid)
    v0 = 0.5 * (lo + hi)
    v_roll = min((5 / 7) * v0 + (2 / 7) * p.spin0_ratio * v0, v0)
    ts = (v0 - v_roll) / a_s
    ds = v0 * ts - 0.5 * a_s * ts ** 2
    tr = v_roll / p.roll_decel

    s = np.zeros_like(t)
    v = np.zeros_like(t)
    m1 = (t > 0) & (t <= ts)
    s[m1] = v0 * t[m1] - 0.5 * a_s * t[m1] ** 2
    v[m1] = v0 - a_s * t[m1]
    m2 = (t > ts) & (t <= ts + tr)
    tt = t[m2] - ts
    s[m2] = ds + v_roll * tt - 0.5 * p.roll_decel * tt ** 2
    v[m2] = v_roll - p.roll_decel * tt
    m3 = t > ts + tr
    s[m3] = ds + v_roll ** 2 / (2 * p.roll_decel)
    th = np.deg2rad(-p.direction_deg)  # + right => clockwise => negative y
    x = p.start_xy[0] + s * np.cos(th)
    y = p.start_xy[1] + s * np.sin(th)
    info = dict(v0=v0, v_roll=v_roll, skid_time=ts, skid_dist=ds, roll_time=tr, stop_time=ts + tr,
                total_dist=float(ds + v_roll ** 2 / (2 * p.roll_decel)))
    return x, y, v, info


def build_texture(p: SynthParams, markers, rng):
    """Mat texture covering the camera footprint (1 mm / px), origin offset returned."""
    x0, x1 = -900.0, p.distance_mm + 900.0
    y0, y1 = -1000.0, 1000.0
    W, H = int((x1 - x0) / TEX_RES), int((y1 - y0) / TEX_RES)
    base = np.array([55, 120, 48], np.float32)  # BGR turf green
    n = rng.normal(0, 1, (H // 4 + 1, W // 4 + 1)).astype(np.float32)
    n = cv2.resize(cv2.GaussianBlur(n, (0, 0), 2), (W, H), interpolation=cv2.INTER_LINEAR)[:H, :W]
    fine = rng.normal(0, 1, (H, W)).astype(np.float32)
    tex = base[None, None, :] * (1 + 0.08 * n[..., None]) + 9 * fine[..., None]
    tex = np.clip(tex, 0, 255).astype(np.uint8)

    def to_px(x, y):
        return (x - x0) / TEX_RES, (y1 - y) / TEX_RES  # y up in world -> rows down

    aruco = cv2.aruco.getPredefinedDictionary(cv2.aruco.DICT_4X4_50)
    for m in markers:
        s = m["size_mm"]
        q = int(s * 1.4)  # white quiet zone
        img = cv2.aruco.generateImageMarker(aruco, m["id"], int(s))
        pad = np.full((q, q), 255, np.uint8)
        o = (q - int(s)) // 2
        pad[o:o + int(s), o:o + int(s)] = img
        cx, cy = to_px(*m["center_mm"])
        r0, c0 = int(round(cy - q / 2)), int(round(cx - q / 2))
        tex[r0:r0 + q, c0:c0 + q] = cv2.cvtColor(pad, cv2.COLOR_GRAY2BGR)
    hx, hy = to_px(*p.hole_xy)
    cv2.circle(tex, (int(round(hx)), int(round(hy))), int(HOLE_DIAMETER_MM / 2), (18, 22, 18), -1, cv2.LINE_AA)
    cv2.circle(tex, (int(round(hx)), int(round(hy))), int(HOLE_DIAMETER_MM / 2) - 8, (8, 10, 8), -1, cv2.LINE_AA)
    return tex, (x0, y1)


def render(p: SynthParams, out_dir: Path):
    rng = np.random.default_rng(p.seed)
    out_dir.mkdir(parents=True, exist_ok=True)
    p.start_xy = (0.0, 0.0)
    p.hole_xy = (p.distance_mm, 0.0)
    markers = make_markers(p)
    cam = Camera.looking_down(center_xy=(p.distance_mm / 2, 0.0), height_mm=p.cam_height_mm, f_px=p.f_px,
                              size=p.size, tilt_deg=p.tilt_deg, yaw_deg=p.yaw_deg,
                              pp_offset=(6.0, -4.0), dist=[p.k1, 0, 0, 0, 0])
    tex, (tx0, ty1) = build_texture(p, markers, rng)
    gx, gy = cam.ground_map(0.0)
    mapx = (gx - tx0) / TEX_RES
    mapy = (ty1 - gy) / TEX_RES
    bg = cv2.remap(tex, mapx, mapy, cv2.INTER_LINEAR, borderValue=(40, 90, 40)).astype(np.float32)

    W, H = p.size
    rays = cam.pixel_rays()
    # shoes (golfer stands at -y side, i.e. right of the line, near the ball)
    def ground_poly_mask(poly_mm):
        uv = cam.project(np.c_[np.asarray(poly_mm), np.zeros(len(poly_mm))]).astype(np.int32)
        m = np.zeros((H, W), np.uint8)
        cv2.fillPoly(m, [uv], 255, cv2.LINE_AA)
        return m.astype(np.float32) / 255

    def paint(img, poly_mm, color, alpha):
        """Alpha-blend a ground polygon into img (in place), touching only its bounding box."""
        uv = cam.project(np.c_[np.asarray(poly_mm), np.zeros(len(poly_mm))])
        x0_, y0_ = np.floor(uv.min(0)).astype(int) - 2
        x1_, y1_ = np.ceil(uv.max(0)).astype(int) + 2
        x0_, y0_ = max(x0_, 0), max(y0_, 0)
        x1_, y1_ = min(x1_, W), min(y1_, H)
        if x1_ <= x0_ or y1_ <= y0_:
            return
        m = np.zeros((y1_ - y0_, x1_ - x0_), np.uint8)
        cv2.fillPoly(m, [np.round((uv - [x0_, y0_]) * 16).astype(np.int32)], 255, cv2.LINE_AA, shift=4)
        a = (m.astype(np.float32) / 255 * alpha)[..., None]
        roi = img[y0_:y1_, x0_:x1_]
        roi[:] = roi * (1 - a) + a * color

    def ellipse_poly(cx, cy, a, b, n=40):
        th = np.linspace(0, 2 * np.pi, n, endpoint=False)
        return np.c_[cx + a * np.cos(th), cy + b * np.sin(th)]

    shoe1 = ground_poly_mask(ellipse_poly(-120, -420, 140, 50))
    shoe2 = ground_poly_mask(ellipse_poly(140, -430, 140, 50))
    bg = bg * (1 - shoe1[..., None]) + shoe1[..., None] * np.array([30, 30, 34])
    shoe_col = np.array([230, 230, 232]) if p.white_shoe else np.array([30, 30, 34])
    bg = bg * (1 - shoe2[..., None]) + shoe2[..., None] * shoe_col
    # soft body shadow
    sh = ground_poly_mask(ellipse_poly(0, -350, 420, 260))
    sh = cv2.GaussianBlur(sh, (0, 0), 25)
    bg *= (1 - 0.25 * sh[..., None])

    pre, post = p.pre_s, p.post_s
    t_rel_probe = np.linspace(0, 20, 20001)
    _, _, _, info = ball_trajectory(p, t_rel_probe)
    holed = False
    # hole capture: first time centre within hole radius with speed < 1.31 m/s
    xs, ys, vs, _ = ball_trajectory(p, t_rel_probe)
    dh = np.hypot(xs - p.hole_xy[0], ys - p.hole_xy[1])
    inside = np.where((dh < HOLE_DIAMETER_MM / 2 - 5) & (vs < 1310) & (t_rel_probe > 0))[0]
    t_drop = None
    if len(inside):
        holed = True
        t_drop = float(t_rel_probe[inside[0]])
    t_end_rel = (t_drop if holed else info["stop_time"]) + post
    n_frames = int(np.ceil((pre + t_end_rel) * p.fps))
    frame_t = np.arange(n_frames) / p.fps  # exposure start, video time
    impact_t = pre

    noise_bank = [rng.normal(0, p.noise_sigma, (H, W, 1)).astype(np.float32) for _ in range(12)]
    light = np.array([0.25, 0.35, 1.0]); light /= np.linalg.norm(light)
    sub = 5
    th = np.deg2rad(-p.direction_deg)
    u = np.array([np.cos(th), np.sin(th)])

    truth_frames = []
    proc = subprocess.Popen(["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "bgr24",
                             "-s", f"{W}x{H}", "-r", str(p.fps), "-i", "-", "-c:v", "libx264", "-preset", "veryfast",
                             "-crf", str(p.crf), "-pix_fmt", "yuv420p", str(out_dir / "putt.mp4")],
                            stdin=subprocess.PIPE)

    for k, t0 in enumerate(frame_t):
        sub_t = t0 + (np.arange(sub) + 0.5) / sub * p.exposure_s
        rel = sub_t - impact_t
        bx, by, bv, _ = ball_trajectory(p, np.maximum(rel, 0))
        acc = bg.copy()
        visible_sub = [not (holed and rel[j] > t_drop) for j in range(sub)]
        # putter head: approaches, strikes at rel=0, follows through then lifts away
        def putter_pos(r):
            vp = info["v0"] / 1.6
            if r < -0.6:
                return None
            if r < 0:  # backstroke + downstroke (smooth)
                back = 160.0
                ph = (r + 0.6) / 0.6
                return -BALL_RADIUS_MM - 12 - back * np.sin(np.pi * ph) * (1 - ph) * 1.8
            if r < 0.25:
                return -BALL_RADIUS_MM - 12 + vp * r - 0.5 * (vp / 0.25) * r ** 2
            return None
        for j in range(sub):
            pp = putter_pos(rel[j])
            if pp is None:
                continue
            c = np.array(p.start_xy) + u * pp
            n_ = np.array([-u[1], u[0]])
            poly = [c + n_ * 55 - u * 12, c - n_ * 55 - u * 12, c - n_ * 55 + u * 12, c + n_ * 55 + u * 12]
            paint(acc, poly, np.array([60, 60, 66]), 1.0 / sub)
        # ball: ray-sphere in bbox, averaged over sub-exposures
        cxy = cam.project([[bx[sub // 2], by[sub // 2], BALL_RADIUS_MM]])[0]
        half = 45 + int(np.ptp(bx) / 1.0 + np.ptp(by) / 1.0)
        u0, u1 = int(max(cxy[0] - half, 0)), int(min(cxy[0] + half, W))
        v0, v1 = int(max(cxy[1] - half, 0)), int(min(cxy[1] + half, H))
        if u1 > u0 and v1 > v0:
            d = rays[v0:v1, u0:u1]
            patch = acc[v0:v1, u0:u1].copy()
            ball_acc = np.zeros_like(patch)
            cov = np.zeros(patch.shape[:2], np.float32)
            for j in range(sub):
                if not visible_sub[j]:
                    continue
                P = np.array([bx[j], by[j], BALL_RADIUS_MM])
                oc = cam.C - P
                b = d @ oc
                cc = oc @ oc - BALL_RADIUS_MM ** 2
                dd = (d * d).sum(-1)
                disc = b * b - dd * cc
                hit = disc > 0
                lam = np.where(hit, (-b - np.sqrt(np.maximum(disc, 0))) / dd, 0)
                pts = cam.C[None, None, :] + lam[..., None] * d
                nrm = (pts - P) / BALL_RADIUS_MM
                shade = 0.35 + 0.65 * np.clip(nrm @ light, 0, 1)
                col = (238 * shade)[..., None] * np.ones(3)
                ball_acc += np.where(hit[..., None], col, 0)
                cov += hit
            covf = (cov / sub)[..., None]
            ball_mean = ball_acc / np.maximum(cov[..., None], 1)
            patch = patch * (1 - covf) + covf * ball_mean
            acc[v0:v1, u0:u1] = patch
        # occluder (hands/shaft shadow) right after impact
        rel_mid = t0 + p.exposure_s / 2 - impact_t
        if 0 <= rel_mid * p.fps < p.occlude_after_impact_frames and p.occlude_after_impact_frames > 0:
            oc_c = np.array(p.start_xy) + u * 10
            paint(acc, ellipse_poly(oc_c[0], oc_c[1] - 25, 30, 40), np.array([45, 50, 55]), 1.0)
        # flicker + noise
        acc *= 1 + p.flicker * np.sin(2 * np.pi * 120 * t0)
        acc += noise_bank[k % len(noise_bank)]
        frame8 = np.clip(acc, 0, 255).astype(np.uint8)
        proc.stdin.write(frame8.tobytes())
        tm = t0 + p.exposure_s / 2 - impact_t
        mx, my, mv, _ = ball_trajectory(p, np.array([max(tm, 0.0)]))
        vis = not (holed and tm > t_drop)
        truth_frames.append({"t": float(t0), "x": float(mx[0]), "y": float(my[0]), "v": float(mv[0]),
                             "visible": bool(vis)})
    proc.stdin.close()
    proc.wait()

    # truth summary
    roll_start_s = info["skid_dist"]
    final = (p.hole_xy if holed else (p.start_xy[0] + info["total_dist"] * u[0], p.start_xy[1] + info["total_dist"] * u[1]))
    # speed when the ball reaches the front edge of the hole (along the target line)
    along_hole = p.distance_mm - HOLE_DIAMETER_MM / 2
    hole_entry = None
    s_all = (xs - p.start_xy[0]) * 1.0  # target line is +x
    idx = np.where((s_all >= along_hole) & (t_rel_probe > 0))[0]
    if len(idx):
        hole_entry = float(vs[idx[0]]) / 1000
    truth = {
        "impact_time_s": impact_t,
        "launch_speed_mps": info["v0"] / 1000,
        "direction_deg": p.direction_deg,
        "skid_distance_mm": roll_start_s,
        "roll_decel_mps2": p.roll_decel / 1000,
        "holed": holed,
        "final_xy_mm": [float(final[0]), float(final[1])],
        "total_distance_mm": float(np.hypot(final[0] - p.start_xy[0], final[1] - p.start_xy[1])),
        "hole_entry_speed_mps": hole_entry,
        "frames": truth_frames,
    }
    setup = {
        "markers": markers,
        "hole_mm": list(p.hole_xy),
        "camera_height_mm": p.cam_height_mm,
        "note": "synthetic",
    }
    pdict = asdict(p)
    (out_dir / "truth.json").write_text(json.dumps(truth))
    (out_dir / "setup.json").write_text(json.dumps(setup, indent=2))
    (out_dir / "params.json").write_text(json.dumps(pdict, indent=2))
    return truth


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--distance", type=float, default=2.0, help="m")
    ap.add_argument("--direction", type=float, default=0.0, help="deg, + right")
    ap.add_argument("--speed-factor", type=float, default=1.1)
    ap.add_argument("--fps", type=float, default=240)
    ap.add_argument("--seed", type=int, default=0)
    a = ap.parse_args()
    p = SynthParams(distance_mm=a.distance * 1000, direction_deg=a.direction, speed_factor=a.speed_factor,
                    fps=a.fps, seed=a.seed)
    t = render(p, Path(a.out))
    print(json.dumps({k: v for k, v in t.items() if k != "frames"}, indent=2))


if __name__ == "__main__":
    main()
