import argparse
import json
import time
from pathlib import Path


QUEUE_PATH = Path(__file__).resolve().parent.parent / "3d-queue" / "queue.json"


def load_queue():
    if not QUEUE_PATH.exists():
        return {"jobs": []}
    return json.loads(QUEUE_PATH.read_text(encoding="utf-8"))


def save_queue(queue):
    QUEUE_PATH.write_text(json.dumps(queue, indent=2) + "\n", encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description="Manage the 3D Kaggle job queue")
    subcommands = parser.add_subparsers(dest="command", required=True)

    add_parser = subcommands.add_parser("add")
    add_parser.add_argument("--models", default="all")
    add_parser.add_argument("--job", choices=["glb-audit", "glb-thumbnails"], default="glb-audit")

    subcommands.add_parser("list")

    args = parser.parse_args()
    queue = load_queue()

    if args.command == "list":
        print(json.dumps(queue, indent=2))
        return

    models = [item.strip() for item in args.models.split(",") if item.strip()] if args.models.strip().lower() != "all" else ["all"]
    item = {
        "id": f"job-{int(time.time())}",
        "models": models,
        "job": args.job,
        "status": "pending",
    }
    queue.setdefault("jobs", []).append(item)
    save_queue(queue)
    print(json.dumps(item, indent=2))


if __name__ == "__main__":
    main()
