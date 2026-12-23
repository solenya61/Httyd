import argparse
import json
import shutil
import subprocess
import sys
import time
from pathlib import Path


REPO_ROOT = Path(__name__).resolve().parent.parent if False else Path.cwd()
TEMPLATE_DIR = REPO_ROOT / "scripts" / "kaggle_3d"


def run(command, check=True):
    print("+", " ".join(command), flush=True)
    result = subprocess.run(command, text=True, capture_output=True)
    if result.stdout:
        print(result.stdout.strip())
    if result.stderr:
        print(result.stderr.strip(), file=sys.stderr)
    if check and result.returncode != 0:
        raise RuntimeError(f"Command failed with exit code {result.returncode}")
    return result


def resolve_models(value):
    if value.strip().lower() == "all":
        return sorted(REPO_ROOT.glob("*.glb"))

    models = []
    for item in value.split(","):
        item = item.strip()
        if not item:
            continue
        path = REPO_ROOT / item
        if not path.is_file():
            raise FileNotFoundError(f"GLB not found: {item}")
        models.append(path)
    return models


def slugify(value):
    allowed = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_"
    slug = "".join(char if char in allowed else "-" for char in value.lower())
    return slug.strip("-")[:80] or "3d-job"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--models", default="all")
    parser.add_argument("--job", choices=["glb-audit", "glb-thumbnails"], default="glb-audit")
    parser.add_argument("--queue")
    parser.add_argument("--owner", required=True)
    parser.add_argument("--output-dir", default="kaggle-output")
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()

    if args.queue:
        queue_path = REPO_ROOT / args.queue
        queue = json.loads(queue_path.read_text(encoding="utf-8"))
        pending = [item for item in queue.get("jobs", []) if item.get("status", "pending") == "pending"]
        if not pending:
            print("No pending 3D jobs")
            return
        for item in pending:
            item["status"] = "running"
            queue_path.write_text(json.dumps(queue, indent=2) + "\n", encoding="utf-8")
            models = ",".join(item.get("models", ["all"]))
            result = run([
                sys.executable,
                str(Path(__file__).resolve()),
                "--models", models,
                "--job", item.get("job", "glb-audit"),
                "--owner", args.owner,
                "--output-dir", args.output_dir,
            ], check=False)
            if result.returncode != 0:
                item["status"] = "failed"
                item["error"] = (result.stderr or result.stdout).strip()
            else:
                item["status"] = "submitted"
                try:
                    data = json.loads(result.stdout[result.stdout.rfind("{"):result.stdout.rfind("}") + 1])
                    item["kernel"] = data.get("kernel")
                except (json.JSONDecodeError, ValueError):
                    pass
            queue_path.write_text(json.dumps(queue, indent=2) + "\n", encoding="utf-8")
        return

    models = resolve_models(args.models)
    if not models:
        raise RuntimeError("No GLB models were selected")

    timestamp = str(int(time.time()))
    kernel_name = slugify(f"3d-{args.job}-{timestamp}")
    kernel_dir = REPO_ROOT / "build" / "kaggle" / kernel_name
    shutil.rmtree(kernel_dir, ignore_errors=True)
    kernel_dir.mkdir(parents=True)

    shutil.copy2(TEMPLATE_DIR / "main.py", kernel_dir / "main.py")
    (kernel_dir / "job.txt").write_text(args.job, encoding="utf-8")
    input_dir = kernel_dir / "input-models"
    input_dir.mkdir()
    for model in models:
        shutil.copy2(model, input_dir / model.name)

    metadata = {
        "id": f"{args.owner}/{kernel_name}",
        "title": f"3D {args.job} {timestamp}",
        "code_file": "main.py",
        "language": "python",
        "kernel_type": "script",
        "is_private": True,
        "enable_gpu": True,
        "enable_internet": True,
        "dataset_sources": [],
        "kernel_sources": [],
        "model_sources": [],
        "competition_sources": [],
    }
    (kernel_dir / "kernel-metadata.json").write_text(json.dumps(metadata, indent=2), encoding="utf-8")

    if args.dry_run:
        print(json.dumps({
            "dry_run": True,
            "kernel": metadata["id"],
            "kernel_dir": str(kernel_dir),
            "selected_models": [model.name for model in models],
        }, indent=2))
        return

    run([sys.executable, "-m", "pip", "install", "-q", "trimesh", "numpy", "torch", "pillow"])

    print(f"Selected {len(models)} GLB files:")
    for model in models:
        print(f"- {model.name}")

    run(["kaggle", "kernels", "push", "-p", str(kernel_dir), "--accelerator", "NvidiaTeslaT4"])

    kernel_ref = metadata["id"]
    deadline = time.time() + 90 * 60
    while time.time() < deadline:
        result = run(["kaggle", "kernels", "status", kernel_ref], check=False)
        combined = f"{result.stdout}\n{result.stderr}".lower()
        if "complete" in combined or "error" in combined or "cancelled" in combined:
            break
        time.sleep(30)

    output_dir = REPO_ROOT / args.output_dir
    output_dir.mkdir(parents=True, exist_ok=True)
    run(["kaggle", "kernels", "output", kernel_ref, "-p", str(output_dir)], check=False)

    print(json.dumps({"kernel": kernel_ref, "selected_models": [m.name for m in models]}))


if __name__ == "__main__":
    main()
