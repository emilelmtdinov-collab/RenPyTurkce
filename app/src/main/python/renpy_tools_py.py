
import os
import inspect
import traceback
import rpycdec

def decompile_folder(input_folder, output_folder):
    os.makedirs(output_folder, exist_ok=True)

    info = []

    for name in ("decompile", "decompile_file"):
        func = getattr(rpycdec, name, None)

        if func is None:
            info.append(name + ": tapılmadı")
            continue

        try:
            info.append(
                name + " imzası: " + str(inspect.signature(func))
            )
        except Exception as e:
            info.append(name + " imzası oxunmadı: " + str(e))

    info.append("Giriş qovluğu: " + input_folder)
    info.append("Çıxış qovluğu: " + output_folder)

    return "\n".join(info)
