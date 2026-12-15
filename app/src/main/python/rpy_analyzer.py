import os
import re
import json
import ast
import traceback


STRING_PATTERN = r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\''
DIALOGUE_RE = re.compile(
    r'^\s*(?:(?P<speaker>[A-Za-z_]\w*)\s+)?'
    r'(?P<text>' + STRING_PATTERN + r')\s*(?:#.*)?$'
)

MENU_RE = re.compile(
    r'^\s*(?P<text>' + STRING_PATTERN + r')\s*:\s*(?:#.*)?$'
)

SCREEN_RE = re.compile(
    r'^\s*(?P<kind>textbutton|text)\s+'
    r'(?P<text>' + STRING_PATTERN + r')'
)


def decode_text(value):
    try:
        result = ast.literal_eval(value)
        if isinstance(result, str):
            return result
    except Exception:
        pass

    return None


def get_indent(line):
    return len(line) - len(line.lstrip(" \t"))


def analyze_file(file_path, relative_path):
    results = []
    menu_indent = None

    with open(
        file_path,
        "r",
        encoding="utf-8-sig"
    ) as file:
        lines = file.readlines()

    for line_number, line in enumerate(lines, start=1):

        stripped = line.strip()

        if not stripped or stripped.startswith("#"):
            continue

        indent = get_indent(line)

        # Menu başlanğıcı
        if re.match(r"^\s*menu\s*:", line):
            menu_indent = indent
            continue

        # Menu blokunun bitməsi
        if menu_indent is not None and indent <= menu_indent:
            menu_indent = None

        # Menu seçimləri
        if menu_indent is not None and indent > menu_indent:

            match = MENU_RE.match(line)

            if match:
                original = decode_text(
                    match.group("text")
                )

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

        # Ekran mətnləri
        match = SCREEN_RE.match(line)

        if match:
            original = decode_text(
                match.group("text")
            )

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

        # Dialoqlar və narrasiya
        match = DIALOGUE_RE.match(line)

        if match:
            original = decode_text(
                match.group("text")
            )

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

    translations = []
    file_count = 0
    errors = []

    if not os.path.isdir(input_folder):
        raise FileNotFoundError(
            "RPY qovluğu tapılmadı: " + input_folder
        )

    for root, dirs, files in os.walk(input_folder):

        dirs.sort()
        files.sort()

        for filename in files:

            if not filename.lower().endswith(".rpy"):
                continue

            file_path = os.path.join(
                root,
                filename
            )

            relative_path = os.path.relpath(
                file_path,
                input_folder
            )

            try:
                extracted = analyze_file(
                    file_path,
                    relative_path
                )

                translations.extend(extracted)
                file_count += 1

            except Exception:
                errors.append({
                    "file": relative_path,
                    "error": traceback.format_exc()
                })

    for index, item in enumerate(
        translations,
        start=1
    ):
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

    parent = os.path.dirname(output_json)

    if parent:
        os.makedirs(parent, exist_ok=True)

    with open(
        output_json,
        "w",
        encoding="utf-8"
    ) as file:

        json.dump(
            output,
            file,
            ensure_ascii=False,
            indent=2
        )

    return {
        "files_analyzed": file_count,
        "total_texts": len(translations),
        "output": output_json
    }
