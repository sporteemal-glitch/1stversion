"""Pinhole camera helpers shared by the synthetic generator and the pipeline."""
from __future__ import annotations

from dataclasses import dataclass, field

import cv2
import numpy as np


def rot_xyz(rx_deg: float, ry_deg: float, rz_deg: float) -> np.ndarray:
    rx, ry, rz = np.deg2rad([rx_deg, ry_deg, rz_deg])
    cx, sx, cy, sy, cz, sz = np.cos(rx), np.sin(rx), np.cos(ry), np.sin(ry), np.cos(rz), np.sin(rz)
    Rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    Ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    Rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    return Rz @ Ry @ Rx


@dataclass
class Camera:
    """World (mat, mm, z up) -> image camera. R maps world vectors into camera axes."""

    K: np.ndarray
    dist: np.ndarray
    R: np.ndarray  # world->camera rotation
    C: np.ndarray  # camera centre in world (mm)
    size: tuple = (1920, 1080)
    _rays: np.ndarray | None = field(default=None, repr=False)

    @staticmethod
    def looking_down(center_xy, height_mm, f_px, size=(1920, 1080), tilt_deg=(0.0, 0.0), yaw_deg=0.0,
                     pp_offset=(0.0, 0.0), dist=None) -> "Camera":
        w, h = size
        K = np.array([[f_px, 0, w / 2 + pp_offset[0]], [0, f_px, h / 2 + pp_offset[1]], [0, 0, 1.0]])
        # camera x = world x, camera y = -world y, camera z = -world z (looking straight down)
        base = np.diag([1.0, -1.0, -1.0])
        R = rot_xyz(tilt_deg[0], tilt_deg[1], 0.0) @ base @ rot_xyz(0, 0, yaw_deg)
        C = np.array([center_xy[0], center_xy[1], height_mm], float)
        d = np.zeros(5) if dist is None else np.asarray(dist, float)
        return Camera(K=K, dist=d, R=R, C=C, size=size)

    @property
    def rvec_tvec(self):
        rvec, _ = cv2.Rodrigues(self.R)
        tvec = -self.R @ self.C
        return rvec, tvec

    def project(self, pts_w: np.ndarray) -> np.ndarray:
        pts_w = np.asarray(pts_w, float).reshape(-1, 3)
        rvec, tvec = self.rvec_tvec
        uv, _ = cv2.projectPoints(pts_w, rvec, tvec, self.K, self.dist)
        return uv.reshape(-1, 2)

    def pixel_rays(self) -> np.ndarray:
        """World-space ray direction for every pixel, shape (h, w, 3)."""
        if self._rays is None:
            w, h = self.size
            uu, vv = np.meshgrid(np.arange(w, dtype=np.float32), np.arange(h, dtype=np.float32))
            pts = np.stack([uu.ravel(), vv.ravel()], -1).reshape(-1, 1, 2)
            n = cv2.undistortPoints(pts, self.K, self.dist).reshape(-1, 2)
            d_c = np.concatenate([n, np.ones((n.shape[0], 1), np.float32)], 1)
            d_w = d_c @ self.R  # R^T * d_c for row vectors
            self._rays = d_w.reshape(h, w, 3).astype(np.float32)
        return self._rays

    def ground_map(self, z: float = 0.0):
        """World (x, y) hit by every pixel ray on plane z."""
        d = self.pixel_rays()
        lam = (z - self.C[2]) / d[..., 2]
        x = self.C[0] + lam * d[..., 0]
        y = self.C[1] + lam * d[..., 1]
        return x.astype(np.float32), y.astype(np.float32)
