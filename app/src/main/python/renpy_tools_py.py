
import os
import traceback
from pathlib import Path

def decompile_folder(input_folder, output_folder):
    os.makedirs(output_folder, exist_ok=True)

    found = 0
    converted = 0
    errors = []

    try:
        import rpycdec
    except Exception:
        return "RPYCDEC IMPORT XƏTASI:\n" + traceback.format_exc()

    for root, dirs, files in os.walk(input_folder):
        for filename in files:
            if filename.lower().endswith((".rpyc", ".rpymc")):
                found += 1
                errors.append(
                    "Tapıldı: " + str(Path(root) / filename)
                )

    return (
        "RPYCDEC versiyası: "
        + str(getattr(rpycdec, "__version__", "naməlum"))
        + "\nTapılan fayl: " + str(found)
        + "\nMövcud modul funksiyaları: "
        + str([x for x in dir(rpycdec) if not x.startswith("_")])
        + "\nÇevirmə hələ başladılmayıb."
    )
