
import os
from rpycdec import decompile


def decompile_folder(input_dir, output_dir):
    os.makedirs(output_dir, exist_ok=True)

    success = 0
    failed = 0
    errors = []

    for root, dirs, files in os.walk(input_dir):
        for filename in files:

            if not filename.lower().endswith((".rpyc", ".rpymc")):
                continue

            input_path = os.path.join(root, filename)

            relative = os.path.relpath(input_path, input_dir)
            output_path = os.path.join(
                output_dir,
                relative[:-1]
            )

            try:
                os.makedirs(
                    os.path.dirname(output_path),
                    exist_ok=True
                )

                decompile(input_path, output_path)
                success += 1

            except Exception as error:
                failed += 1
                errors.append(
                    filename + ": " + str(error)
                )

    return {
        "success": success,
        "failed": failed,
        "errors": errors
    }
