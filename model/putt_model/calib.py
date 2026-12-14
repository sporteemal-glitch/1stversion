"""Mat calibration from ArUco markers, with ball-height (parallax) correction.

Image -> mat plane (z = 0) is a homography fitted to marker points averaged over
many still frames (averaging removes per-frame corner jitter). The ball centre
sits 21.3 mm above the mat, so its image point is pushed away from the camera's
nadir; we correct it either with the full camera pose (when intrinsics are
known) or with the measured camera height.
"""
from __future__ import annotations

from dataclasses import dataclass

import cv2
import numpy as np

ARUCO_DICT = cv2.aruco.DICT_4X4_50


def detect_markers(frames_bgr):
    """Median corner positions per marker id across frames: {id: (4, 2) array}."""
    det = cv2.aruco.ArucoDetector(cv2.aruco.getPredefinedDictionary(ARUCO_DICT),
                                  cv2.aruco.DetectorParameters())
    try:
        p = det.getDetectorParameters()
        p.cornerRefinementMethod = cv2.aruco.CORNER_REFINE_SUBPIX
        det.setDetectorParameters(p)
    except Exception:
        pass
    acc: dict[int, list] = {}
    for f in frames_bgr:
        g = cv2.cvtColor(f, cv2.COLOR_BGR2GRAY) if f.ndim == 3 else f
        corners, ids, _ = det.detectMarkers(g)
        if ids is None:
            continue
        for c, i in zip(corners, ids.ravel()):
            acc.setdefault(int(i), []).append(c.reshape(4, 2))
    return {i: np.median(np.stack(v), axis=0) for i, v in acc.items()}, {i: len(v) for i, v in acc.items()}


def _diag_center(c):
    """Projective centre of a quadrilateral = intersection of its diagonals."""
    p1, p2, p3, p4 = [np.r_[x, 1.0] for x in c]
    l1, l2 = np.cross(p1, p3), np.cross(p2, p4)
    x = np.cross(l1, l2)
    return x[:2] / x[2]


@dataclass
class Calibration:
    H: np.ndarray            # undistorted image px -> mat mm (z = 0)
    K: np.ndarray | None
    dist: np.ndarray | None
    rvec: np.ndarray | None
    tvec: np.ndarray | None
    cam_height_mm: float | None
    nadir_mm: np.ndarray
    image_size: tuple
    rms_mm: float
    scale_err_pct: float
    n_points: int
    markers_used: list
    marker_corners_px: dict | None = None

    # ---- image -> mat -------------------------------------------------
    def _undist(self, uv):
        uv = np.asarray(uv, np.float64).reshape(-1, 1, 2)
        if self.K is not None and self.dist is not None and np.any(self.dist):
            return cv2.undistortPoints(uv, self.K, self.dist, P=self.K).reshape(-1, 2)
        return uv.reshape(-1, 2)

    def px_to_mat(self, uv, z_mm: float = 0.0):
        """Image points -> mat coordinates (mm) of points at height z above the mat."""
        und = self._undist(uv)
        if self.rvec is not None and self.K is not None:
            R, _ = cv2.Rodrigues(self.rvec)
            C = (-R.T @ self.tvec).ravel()
            n = np.c_[und, np.ones(len(und))] @ np.linalg.inv(self.K).T
            d = n @ R  # world directions
            lam = (z_mm - C[2]) / d[:, 2]
            return C[:2] + lam[:, None] * d[:, :2]
        p0 = cv2.perspectiveTransform(und.reshape(-1, 1, 2), self.H).reshape(-1, 2)
        if z_mm and self.cam_height_mm:
            k = (self.cam_height_mm - z_mm) / self.cam_height_mm
            return self.nadir_mm + (p0 - self.nadir_mm) * k
        return p0

    def mat_to_px(self, xy, z_mm: float = 0.0):
        xy = np.asarray(xy, np.float64).reshape(-1, 2)
        if self.rvec is not None and self.K is not None:
            pts = np.c_[xy, np.full(len(xy), z_mm)]
            uv, _ = cv2.projectPoints(pts, self.rvec, self.tvec, self.K, self.dist if self.dist is not None else None)
            return uv.reshape(-1, 2)
        if z_mm and self.cam_height_mm:
            k = (self.cam_height_mm - z_mm) / self.cam_height_mm
            xy = self.nadir_mm + (xy - self.nadir_mm) / k
        und = cv2.perspectiveTransform(xy.reshape(-1, 1, 2), np.linalg.inv(self.H)).reshape(-1, 2)
        if self.K is not None and self.dist is not None and np.any(self.dist):
            n = np.c_[und, np.ones(len(und))] @ np.linalg.inv(self.K).T
            uv, _ = cv2.projectPoints(np.c_[n[:, :2], np.ones(len(n))], np.zeros(3), np.zeros(3), self.K, self.dist)
            return uv.reshape(-1, 2)
        return und

    def mm_per_px(self, uv):
        """Local scale (mm per pixel) at image point uv on the mat plane."""
        uv = np.asarray(uv, float).reshape(1, 2)
        a = self.px_to_mat(uv)[0]
        b = self.px_to_mat(uv + [1, 0])[0]
        c = self.px_to_mat(uv + [0, 1])[0]
        e, f = b - a, c - a
        return float(np.sqrt(abs(e[0] * f[1] - e[1] * f[0])))

    def to_dict(self):
        return {"rms_mm": self.rms_mm, "scale_err_pct": self.scale_err_pct, "n_points": self.n_points,
                "markers_used": self.markers_used, "mode": "pose" if self.rvec is not None else "homography",
                "camera_height_mm": self.cam_height_mm, "nadir_mm": self.nadir_mm.tolist()}


def calibrate(frames_bgr, setup: dict, image_size) -> Calibration:
    found, counts = detect_markers(frames_bgr)
    spec = {m["id"]: m for m in setup["markers"]}
    use = [i for i in spec if i in found]
    if len(use) < 4:
        raise RuntimeError(f"need 4 markers, found {sorted(found)} (expected {sorted(spec)})")
    aligned = bool(setup.get("marker_corners_aligned", False))
    intr = setup.get("intrinsics")
    K = np.array(intr["K"], float) if intr else None
    dist = np.array(intr.get("dist", [0, 0, 0, 0, 0]), float) if intr else None

    def und(pts):
        if K is not None and dist is not None and np.any(dist):
            return cv2.undistortPoints(np.asarray(pts, np.float64).reshape(-1, 1, 2), K, dist, P=K).reshape(-1, 2)
        return np.asarray(pts, float).reshape(-1, 2)

    img_pts, mat_pts = [], []
    side_err = []
    for i in use:
        c = und(found[i])
        cx, cy = spec[i]["center_mm"]
        s = spec[i]["size_mm"]
        if aligned:
            # ArUco corner order TL, TR, BR, BL with marker upright toward +y
            w = np.array([[cx - s / 2, cy + s / 2], [cx + s / 2, cy + s / 2],
                          [cx + s / 2, cy - s / 2], [cx - s / 2, cy - s / 2]])
            img_pts.extend(c)
            mat_pts.extend(w)
        else:
            img_pts.append(_diag_center(c))
            mat_pts.append([cx, cy])
    img_pts = np.array(img_pts, float)
    mat_pts = np.array(mat_pts, float)
    H, _ = cv2.findHomography(img_pts, mat_pts, 0)
    proj = cv2.perspectiveTransform(img_pts.reshape(-1, 1, 2), H).reshape(-1, 2)
    rms = float(np.sqrt(np.mean(np.sum((proj - mat_pts) ** 2, 1))))
    # marker side lengths measured through H vs nominal size: catches wrong size / bad placement
    for i in use:
        q = cv2.perspectiveTransform(und(found[i]).reshape(-1, 1, 2), H).reshape(-1, 2)
        sides = np.linalg.norm(q - np.roll(q, -1, 0), axis=1)
        side_err.append(np.mean(sides) / spec[i]["size_mm"] - 1)
    scale_err = float(np.max(np.abs(side_err)) * 100)

    rvec = tvec = None
    if K is not None:
        obj = np.c_[mat_pts, np.zeros(len(mat_pts))]
        ok, rvec, tvec = cv2.solvePnP(obj, img_pts, K, None, flags=cv2.SOLVEPNP_IPPE if len(obj) >= 4 else 0)
        if not ok:
            rvec = tvec = None
    w, h = image_size
    pp = np.array([[K[0, 2], K[1, 2]]]) if K is not None else np.array([[w / 2, h / 2]])
    nadir = cv2.perspectiveTransform(pp.reshape(-1, 1, 2), H).reshape(2)
    cam_h = setup.get("camera_height_mm")
    if rvec is not None:
        R, _ = cv2.Rodrigues(rvec)
        C = (-R.T @ tvec).ravel()
        nadir = C[:2]
        cam_h = float(C[2])
    return Calibration(H=H, K=K, dist=dist, rvec=rvec, tvec=tvec, cam_height_mm=cam_h, nadir_mm=np.asarray(nadir),
                       image_size=image_size, rms_mm=rms, scale_err_pct=scale_err, n_points=len(img_pts),
                       markers_used=sorted(use), marker_corners_px={i: found[i] for i in found})
