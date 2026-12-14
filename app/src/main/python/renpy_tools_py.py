
import os
import traceback
from pathlib import Path
import rpycdec


def decompile_folder(input_folder, output_folder):
    os.makedirs(output_folder, exist_ok=True)

    try:
        # Bütün RPYC və RP YMC fayllarını qovluq üzrə çevir
        rpycdec.decompile(
            input_folder,
            output_folder
        )

        generated = []

        for root, dirs, files in os.walk(output_folder):
            for filename in files:
                if filename.lower().endswith(".rpy"):
                    generated.append(
                        str(Path(root) / filename)
                    )

        return (
            "DEKOMPİLYASİYA TAMAMLANDI\n"
            "Yaradılan RPY faylları: "
            + str(len(generated))
            + "\n\n"
            + "\n".join(generated[:30])
        )

    except Exception:
        return (
            "DEKOMPİLYASİYA XƏTASI:\n"
            + traceback.format_exc()
        )
