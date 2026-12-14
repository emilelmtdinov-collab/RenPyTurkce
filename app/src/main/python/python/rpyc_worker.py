
import os
from pathlib import Path
from rpycdec import decompile_file


def decompile_folder(input_dir, output_dir):
    input_dir = Path(input_dir)
    output_dir = Path(output_dir)

    output_dir.mkdir(parents=True, exist_ok=True)

    success = 0
    failed = 0
    results = []

    for source in input_dir.rglob("*"):
        if not source.is_file():
            continue

        if source.suffix.lower() not in (".rpyc", ".rpymc"):
            continue

        relative = source.relative_to(input_dir)
        target = output_dir / relative.with_suffix(".rpy")
        target.parent.mkdir(parents=True, exist_ok=True)

        try:
            decompile_file(str(source), str(target))
            success += 1
            results.append(f"OK: {relative}")

        except Exception as error:
            failed += 1
            results.append(f"ERROR: {relative} - {error}")

    return {
        "success": success,
        "failed": failed,
        "results": results
    }
