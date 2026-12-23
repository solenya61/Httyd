import json
import os
import pathlib
import platform
import shutil

import numpy as np


def find_glb_files():
    data_dir = pathlib.Path("/kaggle/input")
    files = sorted(data_dir.rglob("*.glb")) if data_dir.exists() else []
    return files


def inspect_glb(path):
    import trimesh

    try:
        scene = trimesh.load(path, force="scene")
        geometries = list(scene.geometry.values()) if isinstance(scene, trimesh.Scene) else [scene]
        mesh_count = len(geometries)
        vertex_count = sum(len(g.vertices) for g in geometries)
        face_count = sum(len(g.faces) for g in geometries)
        bounds = scene.bounds if isinstance(scene, trimesh.Scene) else scene.bounds
        return {
            "file": path.name,
            "mesh_count": mesh_count,
            "vertex_count": int(vertex_count),
            "face_count": int(face_count),
            "bounds": np.asarray(bounds).tolist(),
        }
    except Exception as exc:
        return {"file": path.name, "error": f"{type(exc).__name__}: {exc}"}


def make_thumbnail(path, output_dir):
    import trimesh

    try:
        scene = trimesh.load(path, force="scene")
        scene = scene.copy()
        scene.apply_scale(1.0)
        png_path = output_dir / f"{path.stem}.png"
        scene.save_image(str(png_path), resolution=(1024, 1024), visible=True)
        return str(png_path)
    except Exception as exc:
        return f"thumbnail_error:{type(exc).__name__}:{exc}"


def main():
    output_dir = pathlib.Path("/kaggle/working/output")
    output_dir.mkdir(parents=True, exist_ok=True)

    job_file = pathlib.Path("/kaggle/working/job.txt")
    if not job_file.exists():
        job_file = pathlib.Path(__file__).parent / "job.txt"
    job = job_file.read_text(encoding="utf-8").strip() if job_file.exists() else "glb-audit"
    files = find_glb_files()

    report = {
        "job": job,
        "platform": platform.platform(),
        "python": platform.python_version(),
        "cuda_visible_devices": os.environ.get("CUDA_VISIBLE_DEVICES"),
        "files": [],
    }

    try:
        import torch
        report["torch_cuda"] = {
            "available": torch.cuda.is_available(),
            "device_count": torch.cuda.device_count(),
            "device_name": torch.cuda.get_device_name(0) if torch.cuda.is_available() else None,
        }
    except Exception as exc:
        report["torch_cuda"] = {"available": False, "error": str(exc)}

    if not files:
        report["error"] = "No GLB files were found in Kaggle input directories"

    for path in files:
        item = inspect_glb(path)
        if job == "glb-thumbnails":
            item["thumbnail"] = make_thumbnail(path, output_dir)
        report["files"].append(item)

    (output_dir / "report.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    shutil.copy(output_dir / "report.json", "/kaggle/working/report.json")


if __name__ == "__main__":
    main()
