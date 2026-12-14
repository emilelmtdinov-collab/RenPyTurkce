import os
import sys
import json
import traceback

def analyze_rpyc(folder):
    results = []

    if not os.path.isdir(folder):
        return {
            "success": False,
            "error": "Qovluq tapılmadı",
            "files": []
        }

    for root, dirs, files in os.walk(folder):
        for filename in files:
            if filename.lower().endswith(".rpyc"):
                path = os.path.join(root, filename)

                results.append({
                    "name": filename,
                    "path": path,
                    "status": "found"
                })

    return {
        "success": True,
        "total": len(results),
        "files": results
    }

if __name__ == "__main__":
    folder = sys.argv[1] if len(sys.argv) > 1 else ""

    try:
        output = analyze_rpyc(folder)
        print(json.dumps(output, ensure_ascii=False, indent=2))
    except Exception as e:
        print(json.dumps({
            "success": False,
            "error": str(e)
        }, ensure_ascii=False))
