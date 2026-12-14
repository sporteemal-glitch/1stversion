"""Overhead putting measurement model (MVP v0).

Pipeline: video timing check -> ArUco calibration -> ball detection/tracking -> metrics.
Coordinates on the mat are millimetres, right-handed, z up: x and y as given in
setup.json (y should point to the LEFT of the putting direction so that
"positive = right" angles come out as a golfer reads them).
"""

BALL_DIAMETER_MM = 42.67
BALL_RADIUS_MM = BALL_DIAMETER_MM / 2.0
HOLE_DIAMETER_MM = 108.0

__version__ = "0.1.0"
