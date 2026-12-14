"""Print sheets for the four calibration markers (ArUco DICT_4X4_50, ids 0-3).

    python -m tools.make_markers --out markers/ [--size-mm 100] [--dpi 300]

Each marker is written as its own A4 PNG at the given dpi; print at 100 % scale
and measure the black square: the measured side length goes into setup.json.
"""
import argparse
from pathlib import Path

import cv2
import numpy as np


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--size-mm", type=float, default=100.0)
    ap.add_argument("--dpi", type=int, default=300)
    a = ap.parse_args()
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    px_per_mm = a.dpi / 25.4
    a4 = (int(210 * px_per_mm), int(297 * px_per_mm))
    side = int(round(a.size_mm * px_per_mm))
    d = cv2.aruco.getPredefinedDictionary(cv2.aruco.DICT_4X4_50)
    for i in range(4):
        page = np.full((a4[1], a4[0]), 255, np.uint8)
        m = cv2.aruco.generateImageMarker(d, i, side)
        y0, x0 = (a4[1] - side) // 2, (a4[0] - side) // 2
        page[y0:y0 + side, x0:x0 + side] = m
        cv2.putText(page, f"id {i}  {a.size_mm:.0f} mm  - arrow points down the putting line", (int(15 * px_per_mm),
                    int(20 * px_per_mm)), cv2.FONT_HERSHEY_SIMPLEX, 1.2, 0, 2, cv2.LINE_AA)
        cv2.arrowedLine(page, (a4[0] // 2, y0 + side + int(20 * px_per_mm)),
                        (a4[0] // 2 + int(40 * px_per_mm), y0 + side + int(20 * px_per_mm)), 0, 6, tipLength=0.3)
        cv2.imwrite(str(out / f"marker_{i}.png"), page)
    print(f"wrote 4 sheets to {out}")


if __name__ == "__main__":
    main()
