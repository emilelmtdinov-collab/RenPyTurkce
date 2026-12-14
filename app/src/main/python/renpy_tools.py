
import os
import subprocess
from pathlib import Path


def decompile_folder(input_dir, output_dir):
    source = Path(input_dir)
    output = Path(output_dir)

    output.mkdir(parents=True, exist_ok=True)

    if not source.exists():
        return {
            "success": 0,
            "failed": 0,
            "results": ["Mənbə qovluğu tapılmadı."]
        }

    files = list(source.rglob("*.rpyc"))
    files += list(source.rglob("*.rpymc"))

    success = 0
    failed = 0
    results = []

    for file in files:
        try:
            relative = file.relative_to(source)
            target = output / relative.with_suffix(".rpy")
            target.parent.mkdir(parents=True, exist_ok=True)

            result = subprocess.run(
                [
                    "rpycdec",
                    "decompile",
                    str(file),
                    "-o",
                    str(target.parent)
                ],
                capture_output=True,
                text=True,
                timeout=60
            )

            if result.returncode == 0 and target.exists():
                success += 1
                results.append("OK: " + str(relative))
            else:
                failed += 1
                results.append(
                    "XƏTA: " + str(relative) + " " +
                    result.stderr[:300]
                )

        except Exception as error:
            failed += 1
            results.append("XƏTA: " + str(error))

    return {
        "success": success,
        "failed": failed,
        "results": results
    }
