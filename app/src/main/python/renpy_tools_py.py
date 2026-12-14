import os
from pathlib import Path

def decompile_folder(input_folder, output_folder):
    os.makedirs(output_folder, exist_ok=True)

    converted = 0
    failed = 0

    for root, dirs, files in os.walk(input_folder):
        for filename in files:
            if not filename.lower().endswith(".rpyc"):
                continue

            source = Path(root) / filename

            try:
                from rpycdec import decompile
                result = decompile(str(source))

                if isinstance(result, str):
                    output = Path(output_folder) / (
                        source.stem + ".rpy"
                    )
                    output.write_text(result, encoding="utf-8")
                    converted += 1
                else:
                    failed += 1

            except Exception:
                failed += 1

    return f"Çevrilən: {converted}, Xəta: {failed}"
