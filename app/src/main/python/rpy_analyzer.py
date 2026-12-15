import os
import re
import json
import ast

STRING = r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\' '

# Sondakı boşluğu silərək istifadə edirik.
STRING = STRING.rstrip()

DIALOGUE_RE = re.compile(
    r'^\s*(?:(?P<speaker>[A-Za-z_]\w*)\s+)?'
    r'(?P<text>' + STRING + r')\s*(?:#.*)?$'
)

MENU_RE = re.compile(
    r'^\s*(?P<text>' + STRING + r')\s*:\s*(?:#.*)?$'
)

SCREEN_RE = re.compile(
    r'^\s*(?P<kind>textbutton|text)\s+'
    r'(?P<text>' + STRING + r')'
)


def decode_text(value):
    try:
        result = ast.literal_eval(value)
        return result if isinstance(result, str) else None
    except Exception:
        return None


def get_indent(line):
    return len(line) - len(line.lstrip(" \t"))


def analyze_file(file_path, relative_path):

    results = []
    menu_indent = None

    with open(file_path, "r", encoding="utf-8-sig") as f:
        lines = f.readlines()

    for line_number, line in enumerate(lines, 1):

        if not line.strip() or line.lstrip().startswith("#"):
            continue

        indent = get_indent(line)

        if re.match(r"^\s*menu\s*:", line):
            menu_indent = indent
            continue

        if menu_indent is not None and indent <= menu_indent:
            menu_indent = None

        if menu_indent is not None and indent > menu_indent:

            match = MENU_RE.match(line)

            if match:
                original = decode_text(match.group("text"))

                if original is not None:
                    results.append({
                        "file": relative_path,
                        "line": line_number,
                        "speaker": "",
                        "original": original,
                        "translated": "",
                        "type": "menu"
                    })

                continue

        match = SCREEN_RE.match(line)

        if match:
            original = decode_text(match.group("text"))

            if original is not None:
                results.append({
                    "file": relative_path,
                    "line": line_number,
                    "speaker": "",
                    "original": original,
                    "translated": "",
                    "type": "screen_text"
                })

            continue

        match = DIALOGUE_RE.match(line)

        if match:
            original = decode_text(match.group("text"))

            if original is not None:
                results.append({
                    "file": relative_path,
                    "line": line_number,
                    "speaker": match.group("speaker") or "",
                    "original": original,
                    "translated": "",
                    "type": "dialogue"
                })

    return results


def analyze_folder(input_folder, output_json):

    if not os.path.isdir(input_folder):
        raise FileNotFoundError(input_folder)

    translations = []
    file_count = 0
    errors = []

    for root, dirs, files in os.walk(input_folder):

        dirs.sort()
        files.sort()

        for filename in files:

            if not filename.lower().endswith(".rpy"):
                continue

            path = os.path.join(root, filename)

            relative = os.path.relpath(
                path, input_folder
            )

            try:
                translations.extend(
                    analyze_file(path, relative)
                )
                file_count += 1

            except Exception as error:
                errors.append({
                    "file": relative,
                    "error": str(error)
                })

    for index, item in enumerate(translations, 1):
        item["id"] = index

    output = {
        "version": 1,
        "source_folder": os.path.basename(
            os.path.normpath(input_folder)
        ),
        "files_analyzed": file_count,
        "total_texts": len(translations),
        "errors": errors,
        "translations": translations
    }

    os.makedirs(
        os.path.dirname(output_json) or ".",
        exist_ok=True
    )

    with open(output_json, "w", encoding="utf-8") as f:
        json.dump(
            output,
            f,
            ensure_ascii=False,
            indent=2
        )

    return {
        "files_analyzed": file_count,
        "total_texts": len(translations),
        "output": output_json
    }
