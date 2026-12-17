import os
import sys
import json
import time
import hashlib
import tempfile
from pathlib import Path

import pandas as pd
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

NAV = Path(os.environ.get(
    "NAVIGATION_HOME",
    str(Path.home() / "Downloads/navigation-telemetry-validator")
))

sys.path.insert(0, str(NAV))

from app.gps_validator import validate_trajectory

app = FastAPI(title="FaultLine Navigation Adapter")

DATA = NAV / "data/geolife.csv"
OUTPUT = Path(__file__).resolve().parent / "output"
OUTPUT.mkdir(exist_ok=True)


class Job(BaseModel):
    run_id: str = Field(pattern=r"^[a-zA-Z0-9_-]{1,64}$")


def load_data():
    return pd.read_csv(DATA, sep=";").rename(columns={
        "X": "longitude",
        "Y": "latitude",
        "t": "timestamp"
    })


def save_json(path, data):
    # Atomic replacement prevents partially written reports.
    with tempfile.NamedTemporaryFile(
        mode="w", dir=OUTPUT, delete=False
    ) as f:
        json.dump(data, f, indent=2)
        temp = Path(f.name)

    os.replace(temp, path)


@app.get("/health")
def health():
    return {"status": "ok"}


@app.post("/inspect")
def inspect(job: Job):
    df = load_data()

    result = {
        "run_id": job.run_id,
        "observations": len(df),
        "trajectories": int(df["trajectory_id"].nunique()),
        "dataset_sha256": hashlib.sha256(
            DATA.read_bytes()
        ).hexdigest()
    }

    save_json(OUTPUT / f"{job.run_id}-inspection.json", result)
    return result


@app.post("/validate")
def validate(job: Job):
    path = OUTPUT / f"{job.run_id}-validation.json"

    # Reuse persisted results if a task is retried.
    if path.exists():
        return {
            **json.loads(path.read_text()),
            "cached": True
        }

    inspection = OUTPUT / f"{job.run_id}-inspection.json"

    if not inspection.exists():
        raise HTTPException(409, "Inspection required")

    metadata = json.loads(inspection.read_text())

    if metadata["dataset_sha256"] != hashlib.sha256(
        DATA.read_bytes()
    ).hexdigest():
        raise HTTPException(409, "Dataset changed")

    started = time.perf_counter()
    result = validate_trajectory(load_data())

    flagged = result[result["anomaly"] != ""]

    report = {
        "run_id": job.run_id,
        "observations": len(result),
        "flagged_observations": len(flagged),
        "anomaly_breakdown": flagged["anomaly"]
            .str.split("; ").explode().value_counts().to_dict(),
        "processing_seconds": round(
            time.perf_counter() - started, 4
        )
    }

    save_json(path, report)

    return {**report, "cached": False}


@app.post("/report")
def report(job: Job):
    path = OUTPUT / f"{job.run_id}-validation.json"

    if not path.exists():
        raise HTTPException(409, "Validation required")

    result = {
        **json.loads(path.read_text()),
        "status": "COMPLETED"
    }

    save_json(OUTPUT / f"{job.run_id}-report.json", result)

    return result
