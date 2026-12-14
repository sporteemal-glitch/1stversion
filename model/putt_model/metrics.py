"""Putt metrics from a tracked ball path on the mat (mm, s)."""
from __future__ import annotations

import numpy as np

from . import BALL_RADIUS_MM, HOLE_DIAMETER_MM

STIMP_RELEASE_MPS = 1.83  # assumed stimpmeter release speed (experimental metric only)


def local_velocity(t, p, half_window_s=0.03, min_pts=5):
    """Velocity of p(t) (n x 2) by local quadratic fits; robust to uneven timestamps."""
    v = np.full_like(p, np.nan, dtype=float)
    for i in range(len(t)):
        m = np.abs(t - t[i]) <= half_window_s
        if m.sum() < min_pts:
            continue
        tau = t[m] - t[i]
        A = np.c_[np.ones_like(tau), tau, tau ** 2]
        coef, *_ = np.linalg.lstsq(A, p[m], rcond=None)
        v[i] = coef[1]
    return v


def _signed_angle_right(u_target, d):
    """Angle of d relative to u_target in degrees, positive = to the right (clockwise from above)."""
    cross = u_target[0] * d[1] - u_target[1] * d[0]
    dot = u_target @ d
    return float(-np.degrees(np.arctan2(cross, dot)))


def compute(t, xy, good, hole_xy, image_edge_flags=None, launch_disp_mm=4.0,
            dir_window_mm=(15.0, 350.0), speed_window_s=0.08, end_reason=None):
    """Return (status, metrics dict, extras).

    t: capture times (s); xy: ball-centre positions on the mat (mm); good: bool mask of
    trustworthy detections (full, unoccluded blob).
    """
    out = {}
    extras = {}
    if len(t) < 10:
        return "no_ball", out, extras
    hole = np.asarray(hole_xy, float)

    # ---- address position and launch frame
    d_first = np.linalg.norm(xy - xy[0], axis=1)
    moving = np.where(d_first > launch_disp_mm * 3)[0]
    if len(moving) == 0:
        return "no_launch", out, extras
    pre = np.arange(0, max(moving[0] - 1, 1))
    S = np.median(xy[pre], axis=0)
    disp = np.linalg.norm(xy - S, axis=1)
    cand = np.where(disp > launch_disp_mm)[0]
    i0 = None
    for c in cand:
        if c + 3 < len(disp) and np.all(np.diff(disp[c:c + 4]) > 0):
            i0 = c
            break
    if i0 is None:
        return "no_launch", out, extras
    u_t = (hole - S) / np.linalg.norm(hole - S)
    extras["address_mm"] = S.tolist()
    extras["launch_index"] = int(i0)

    # ---- initial direction from the early straight part
    seg = (disp >= dir_window_mm[0]) & (disp <= dir_window_mm[1]) & good
    seg[:i0] = False
    if seg.sum() < 4:
        return "too_few_points", out, extras
    P = xy[seg]
    c = P.mean(0)
    _, _, vt = np.linalg.svd(P - c)
    d = vt[0]
    if d @ (P[-1] - P[0]) < 0:
        d = -d
    out["start_direction_deg"] = _signed_angle_right(u_t, d)
    extras["start_dir_vec"] = d.tolist()

    # ---- launch speed: quadratic fit of distance along the start line, extrapolated to s = 0
    s_line = (xy - S) @ d
    w = good.copy()
    w[:i0] = False
    t_first = t[np.argmax(w & (s_line > 8.0))]
    win = w & (s_line > 8.0) & (t <= t_first + speed_window_s)
    if win.sum() >= 5:
        tau = t[win] - t_first
        A = np.c_[np.ones_like(tau), tau, tau ** 2]
        c0, c1, c2 = np.linalg.lstsq(A, s_line[win], rcond=None)[0]
        roots = np.roots([c2, c1, c0]) if abs(c2) > 1e-9 else np.array([-c0 / c1])
        roots = roots[np.isreal(roots)].real
        roots = roots[(roots <= 0.005) & (roots > -0.2)]
        tl = roots.max() if len(roots) else 0.0
        out["launch_speed_mps"] = float((c1 + 2 * c2 * tl) / 1000)
        out["first_observed_speed_mps"] = float(c1 / 1000)
        extras["launch_time_s"] = float(t_first + tl)
    # ---- speed profile
    v = local_velocity(t, xy)
    speed = np.linalg.norm(v, axis=1)
    extras["speed_mps"] = (speed / 1000).tolist()

    # ---- end state
    status = "stopped"
    last = xy[-1]
    dist_last_to_hole = np.linalg.norm(last - hole)
    # trailing still run: points within 3 mm of the median of the last 0.1 s
    tail = t >= t[-1] - 0.1
    rest = np.median(xy[tail], axis=0)
    k_rest = len(t) - 1
    while k_rest - 1 > i0 and np.linalg.norm(xy[k_rest - 1] - rest) < 3.0:
        k_rest -= 1
    is_still = t[-1] - t[k_rest] >= 0.1 and np.all(np.linalg.norm(xy[tail] - rest, axis=1) < 3.0)
    status = "stopped"
    last = xy[-1]
    dist_last_to_hole = np.linalg.norm(last - hole)
    if end_reason == "lost" and dist_last_to_hole < HOLE_DIAMETER_MM / 2 + 3 * BALL_RADIUS_MM:
        status = "holed"
        final = hole.copy()
    elif end_reason == "lost":
        status = "out_of_view"
        final = None
    elif is_still:
        final = np.median(xy[k_rest:], axis=0)
    else:
        status = "moving_at_end"
        final = last
    if final is not None:
        rel = final - hole
        n_right = np.array([u_t[1], -u_t[0]])
        out["final_long_mm"] = float(rel @ u_t)       # + past the hole, - short
        out["final_right_mm"] = float(rel @ n_right)  # + right of the hole
        out["total_distance_mm"] = float(np.linalg.norm(final - S))
        out["final_xy_mm"] = final.tolist()
    out["holed"] = status == "holed"

    # ---- speed at the front edge of the hole
    along = (xy - S) @ u_t
    A_edge = np.linalg.norm(hole - S) - HOLE_DIAMETER_MM / 2
    idx = np.where((along >= A_edge) & (np.arange(len(t)) >= i0))[0]
    if len(idx) and idx[0] > 0 and np.isfinite(speed[idx[0]]):
        j = idx[0]
        f = (A_edge - along[j - 1]) / max(along[j] - along[j - 1], 1e-6)
        s0 = speed[j - 1] if np.isfinite(speed[j - 1]) else speed[j]
        out["hole_entry_speed_mps"] = float((s0 + f * (speed[j] - s0)) / 1000)
    else:
        out["hole_entry_speed_mps"] = None

    # ---- rolling deceleration and stimp (experimental)
    lv = out.get("launch_speed_mps")
    if lv:
        mv = (np.arange(len(t)) > i0) & good & np.isfinite(speed) & (speed < 0.6 * lv * 1000) & (speed > 150)
        if status == "holed":
            mv &= along < A_edge
        if mv.sum() >= 10:
            slope = np.polyfit(t[mv], speed[mv], 1)[0]
            dec = -slope / 1000
            if dec > 0.05:
                out["roll_decel_mps2"] = float(dec)
                out["stimp_ft_experimental"] = float(STIMP_RELEASE_MPS ** 2 / (2 * dec) / 0.3048)
    return status, out, extras
