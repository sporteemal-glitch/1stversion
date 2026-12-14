"""Render a set of synthetic putts with known truth, analyse each, and report the errors.

    python -m eval.run_synth --out DIR [--n 24] [--jobs 4] [--seed 1]

Run from the model/ directory. Results: DIR/cases.csv and DIR/summary.json.
"""
from __future__ import annotations

import argparse
import csv
import json
import time
from concurrent.futures import ProcessPoolExecutor
from dataclasses import asdict
from pathlib import Path

import numpy as np

from putt_model.analyze import analyze
from synth.generate import SynthParams, render

TARGETS = {"direction_deg": 0.5, "launch_speed_mps": 0.10, "final_pos_mm": 50.0}


def make_cases(n, seed):
    rng = np.random.default_rng(seed)
    cases = []
    dists = [1.0, 1.5, 2.0, 2.5]
    for i in range(n):
        cases.append(dict(
            distance_mm=1000 * dists[i % len(dists)],
            direction_deg=float(rng.uniform(-2.0, 2.0)),
            speed_factor=float(rng.choice([0.85, 0.95, 1.05, 1.15, 1.3])),
            roll_decel=float(rng.uniform(500, 750)),          # about stimp 7.5-11
            spin0_ratio=float(rng.uniform(-0.1, 0.3)),
            tilt_deg=(float(rng.uniform(-1.5, 1.5)), float(rng.uniform(-1.5, 1.5))),
            yaw_deg=float(rng.uniform(-3, 3)),
            cam_height_mm=float(rng.uniform(2200, 2500)),
            exposure_s=float(rng.choice([1 / 2000, 1 / 1000, 1 / 500])),
            noise_sigma=float(rng.uniform(1.5, 4.0)),
            seed=int(rng.integers(1_000_000)),
        ))
    for c in cases:
        # all four markers (x from -400 to L+400 mm) plus tilt/yaw margin must fit the 1920 px width
        need = (c["distance_mm"] + 1100) * 1380.0 / 1920
        if c["distance_mm"] >= 2500:
            c["cam_height_mm"] = max(c["cam_height_mm"], need + 80)
    return cases


def run_case(args):
    i, case, out, use_intr = args
    d = Path(out) / f"c{i:03d}"
    d.mkdir(parents=True, exist_ok=True)
    p = SynthParams(**case)
    t0 = time.time()
    if not (d / "truth.json").exists():
        render(p, d)
    t1 = time.time()
    setup = json.load(open(d / "setup.json"))
    if use_intr:  # per-phone-model lens profile, measured once with a checkerboard
        setup["intrinsics"] = {"K": [[p.f_px, 0, p.size[0] / 2], [0, p.f_px, p.size[1] / 2], [0, 0, 1]],
                               "dist": [p.k1, 0, 0, 0, 0]}
    truth = json.load(open(d / "truth.json"))
    try:
        res, _ = analyze(str(d / "putt.mp4"), setup)
        err = None
    except Exception as e:  # noqa: BLE001
        res, err = {"status": "error"}, repr(e)
    t2 = time.time()
    json.dump(res, open(d / ("result.json" if use_intr else "result_nointr.json"), "w"), indent=2, default=float)
    m = res.get("metrics", {})
    row = {"case": i, **{k: case[k] for k in ("distance_mm", "direction_deg", "speed_factor", "roll_decel",
                                                "spin0_ratio", "exposure_s", "cam_height_mm")},
           "status": res.get("status"), "error": err,
           "truth_holed": truth["holed"], "meas_holed": m.get("holed"),
           "truth_dir": truth["direction_deg"], "meas_dir": m.get("start_direction_deg"),
           "truth_v0": truth["launch_speed_mps"], "meas_v0": m.get("launch_speed_mps"),
           "meas_v_first": m.get("first_observed_speed_mps"),
           "truth_entry": truth.get("hole_entry_speed_mps"), "meas_entry": m.get("hole_entry_speed_mps"),
           "truth_decel": truth["roll_decel_mps2"], "meas_decel": m.get("roll_decel_mps2"),
           "render_s": round(t1 - t0, 1), "analyze_s": round(t2 - t1, 1)}
    if m.get("final_xy_mm") is not None:
        row["final_err_mm"] = float(np.hypot(*(np.array(m["final_xy_mm"]) - np.array(truth["final_xy_mm"]))))
    else:
        row["final_err_mm"] = None
    return row


def _stats(e):
    e = np.array([x for x in e if x is not None and np.isfinite(x)], float)
    if len(e) == 0:
        return None
    a = np.abs(e)
    return {"n": int(len(e)), "bias": float(e.mean()), "sd": float(e.std(ddof=1)) if len(e) > 1 else 0.0,
            "mae": float(a.mean()), "p95_abs": float(np.percentile(a, 95)), "max_abs": float(a.max()),
            "loa": [float(e.mean() - 1.96 * e.std(ddof=1)), float(e.mean() + 1.96 * e.std(ddof=1))] if len(e) > 2 else None}


def summarize(rows):
    ok = [r for r in rows if r["status"] in ("stopped", "holed")]
    diff = lambda a, b: [r[a] - r[b] if r[a] is not None and r[b] is not None else None for r in ok]  # noqa: E731
    s = {
        "n_cases": len(rows),
        "analysis_success_rate": len(ok) / max(len(rows), 1),
        "status_counts": {k: sum(r["status"] == k for r in rows) for k in sorted({r["status"] for r in rows})},
        "holed_agreement": float(np.mean([r["truth_holed"] == r["meas_holed"] for r in ok])) if ok else None,
        "direction_deg": _stats(diff("meas_dir", "truth_dir")),
        "launch_speed_mps": _stats(diff("meas_v0", "truth_v0")),
        "first_observed_speed_mps": _stats(diff("meas_v_first", "truth_v0")),
        "final_position_mm": _stats([r["final_err_mm"] for r in ok if not r["truth_holed"]]),
        "hole_entry_speed_mps": _stats(diff("meas_entry", "truth_entry")),
        "roll_decel_mps2": _stats(diff("meas_decel", "truth_decel")),
        "targets": TARGETS,
    }
    return s


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--n", type=int, default=24)
    ap.add_argument("--jobs", type=int, default=4)
    ap.add_argument("--seed", type=int, default=1)
    ap.add_argument("--no-intrinsics", action="store_true", help="analyse without the lens profile")
    a = ap.parse_args()
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    cases = make_cases(a.n, a.seed)
    json.dump([{**c, "tilt_deg": list(c["tilt_deg"])} for c in cases], open(out / "cases.json", "w"), indent=1)
    with ProcessPoolExecutor(a.jobs) as ex:
        rows = list(ex.map(run_case, [(i, c, str(out), not a.no_intrinsics) for i, c in enumerate(cases)]))
    with open(out / "cases.csv", "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        w.writeheader()
        w.writerows(rows)
    s = summarize(rows)
    json.dump(s, open(out / "summary.json", "w"), indent=2)
    print(json.dumps(s, indent=2))


if __name__ == "__main__":
    main()
