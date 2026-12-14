"""Unit tests that need no video: metrics on analytic paths, timing checks, calibration geometry."""
import numpy as np
import pytest

from putt_model import BALL_RADIUS_MM
from putt_model.geometry import Camera
from putt_model.metrics import compute
from putt_model.video import check_timing


def _roll_path(v0=1500.0, decel=600.0, deg=1.0, fps=240.0, pre=0.5, post=0.4, noise=0.0, seed=0):
    rng = np.random.default_rng(seed)
    t_stop = v0 / decel
    t = np.arange(0, pre + t_stop + post, 1 / fps)
    tau = np.clip(t - pre, 0, t_stop)
    s = v0 * tau - 0.5 * decel * tau ** 2
    a = np.radians(-deg)  # + deg = right = toward -y
    xy = np.c_[s * np.cos(a), s * np.sin(a)] + rng.normal(0, noise, (len(t), 2))
    return t, xy, s[-1]


def test_direction_speed_and_final_position():
    t, xy, total = _roll_path(noise=0.5)
    hole = (1500.0, 0.0)
    status, m, _ = compute(t, xy, np.ones(len(t), bool), hole)
    assert status == "stopped"
    assert m["start_direction_deg"] == pytest.approx(1.0, abs=0.1)
    assert m["launch_speed_mps"] == pytest.approx(1.5, abs=0.03)
    assert m["total_distance_mm"] == pytest.approx(total, abs=3)
    assert m["final_right_mm"] > 0  # pushed right
    assert m["roll_decel_mps2"] == pytest.approx(0.6, rel=0.05)


def test_left_is_negative():
    t, xy, _ = _roll_path(deg=-2.0)
    _, m, _ = compute(t, xy, np.ones(len(t), bool), (1500.0, 0.0))
    assert m["start_direction_deg"] == pytest.approx(-2.0, abs=0.05)


def test_holed_when_lost_at_hole():
    t, xy, total = _roll_path(v0=1500, decel=600)  # stops at 1875 mm
    hole = (1200.0, 0.0)
    keep = xy[:, 0] < hole[0] - 10
    status, m, _ = compute(t[keep], xy[keep], np.ones(keep.sum(), bool), hole, end_reason="lost")
    assert status == "holed" and m["holed"]
    v_edge = np.sqrt(1500 ** 2 - 2 * 600 * (1200 - 54)) / 1000
    assert m["hole_entry_speed_mps"] == pytest.approx(v_edge, abs=0.03)


def test_timing_slow_motion_rescale_and_drops():
    ts = np.arange(0, 2, 1 / 30)  # 240 fps capture exported at 30 fps playback
    t, rep = check_timing(ts, 30.0, capture_fps=240.0)
    assert rep.ok and rep.time_scale == pytest.approx(0.125)
    assert t[-1] == pytest.approx(ts[-1] / 8)
    ts2 = np.delete(np.arange(0, 1, 1 / 240), [100, 101])
    _, rep2 = check_timing(ts2, 240.0)
    assert rep2.dropped_frames == 2
    _, rep3 = check_timing(np.arange(0, 1, 1 / 30), 30.0)
    assert not rep3.ok


def test_camera_projection_and_parallax():
    cam = Camera.looking_down((1000.0, 0.0), 2300.0, 1380.0, (1920, 1080), (0.0, 0.0), 0.0, (0, 0), None)
    p_ball = np.array([[1500.0, 200.0, BALL_RADIUS_MM]])
    uv = cam.project(p_ball)
    # naive mat-plane reading of the ball centre is pushed away from the nadir by H/(H-r)
    from putt_model.calib import Calibration
    Hm = np.eye(3)
    nad = np.array([1000.0, 0.0])
    cal = Calibration(H=Hm, K=None, dist=None, rvec=None, tvec=None, cam_height_mm=2300.0, nadir_mm=nad,
                      image_size=(1920, 1080), rms_mm=0, scale_err_pct=0, n_points=4, markers_used=[0, 1, 2, 3])
    naive = nad + (p_ball[0, :2] - nad) * 2300.0 / (2300.0 - BALL_RADIUS_MM)
    fixed = cal.px_to_mat(naive, z_mm=BALL_RADIUS_MM)[0]
    assert np.allclose(fixed, p_ball[0, :2], atol=1e-6)
    assert uv.shape == (1, 2)


def test_lens_calibration_recovers_distortion():
    import cv2
    from tools.calib_lens import calibrate_from_frames
    K = np.array([[1380.0, 0, 960], [0, 1380.0, 540], [0, 0, 1]])
    dist = np.array([-0.05, 0.0, 0, 0, 0])
    rng = np.random.default_rng(3)
    frames = []
    sq = 25.0
    for _ in range(14):
        rvec = rng.normal(0, 0.35, 3)
        tvec = np.array([rng.uniform(-250, 50), rng.uniform(-150, 30), rng.uniform(550, 800)])
        img = np.full((1080, 1920), 255, np.uint8)
        for i in range(-1, 9):  # 10 x 7 squares -> 9 x 6 inner corners
            for j in range(-1, 6):
                if (i + j) % 2:
                    continue
                corners = np.array([[i, j], [i + 1, j], [i + 1, j + 1], [i, j + 1]], float) * sq
                edge = []
                for k in range(4):
                    p0, p1 = corners[k], corners[(k + 1) % 4]
                    for s in np.linspace(0, 1, 6)[:-1]:
                        edge.append(p0 + s * (p1 - p0))
                edge = np.c_[np.array(edge), np.zeros(len(edge))]
                uv, _ = cv2.projectPoints(edge, rvec, tvec, K, dist)
                cv2.fillPoly(img, [np.round(uv.reshape(-1, 2) * 4).astype(np.int32)], 0, cv2.LINE_AA, shift=2)
        frames.append(cv2.GaussianBlur(img, (3, 3), 0))
    res = calibrate_from_frames(frames, 9, 6, sq)
    assert res["views"] >= 8
    assert res["K"][0][0] == pytest.approx(1380, rel=0.02)
    assert res["dist"][0] == pytest.approx(-0.05, abs=0.02)
