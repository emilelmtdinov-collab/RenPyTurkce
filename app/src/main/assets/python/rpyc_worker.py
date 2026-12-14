
import os
import sys
import json

def analyze_rpyc(folder):
    results = []

    for root, dirs, files in os.walk(folder):
        for filename in files:
            if filename.lower().endswith(".rpyc"):
                path = os.path.join(root, filename)

                results.append({
                    "name": filename,
                    "path": path,
                    "status": "found"
                })

    return results


if __name__ == "__main__":
    folder = sys.argv[1] if len(sys.argv) > 1 else ""

    print(json.dumps(
        analyze_rpyc(folder),
        ensure_ascii=False,
        indent=2
    ))
