
import os
import re
import json
import ast


DIALOGUE_RE = re.compile(
    r"""^\s*(?:(?P<speaker>[A-Za-z_]\w*)\s+)?(?P<text>"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')\s*$"""
)

MENU_RE = re.compile(
    r"""^\s*(?P<text>"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')\s*:\s*(?:#.*)?$"""
)

SCREEN_RE = re.compile(
    r"""^\s*(?P<kind>textbutton|text|button|label)\s+(?P<text>"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')"""
)


def decode_text(value):
    try:
        return ast.literal_eval(value)
    except (ValueError, SyntaxError):
        return None


def get_indent(line):
    return len(line) - len(line.lstrip(" \t"))


def analyze_file(file_path, relative_path):
    results = []
    menu_indent = None

    with open(file_path, "r", encoding="utf-8-sig") as f:
        lines = f.readlines()

    for line_number, line in enumerate(lines, start=1):
        stripped = line.strip()

        if not stripped or stripped.startswith("#"):
            continue

        indent = get_indent(line)

        # Menu blokunun başlanması
        if re.match(r"^\s*menu\s*:", line):
            menu_indent = indent
            continue

        # Menu blokundan çıxış
        if menu_indent is not None and indent <= menu_indent:
            menu_indent = None

        # Menyu seçimləri
        if menu_indent is not None and indent > menu_indent:
            match = MENU_RE.match(line)

            if match:
                original = decode_text(match.group("text"))

                if original:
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
            original = decode_text(match.group("text"))

            if original:
                results.append({
                    "file": relative_path,
                    "line": line_number,
                    "speaker": "",
                    "original": original,
                    "translated": "",
                    "type": "screen_text"
                })
            continue

        # Dialoq və narrasiya
        match = DIALOGUE_RE.match(line)

        if match:
            original = decode_text(match.group("text"))

            if original:
                speaker = match.group("speaker") or ""

                results.append({
                    "file": relative_path,
                    "line": line_number,
                    "speaker": speaker,
                    "original": original,
                    "translated": "",
                    "type": "dialogue"
                })

    return results


def analyze_folder(input_folder, output_json):
    translations = []
    file_count = 0

    for root, dirs, files in os.walk(input_folder):
        dirs.sort()
        files.sort()

        for filename in files:
            if not filename.lower().endswith(".rpy"):
                continue

            file_path = os.path.join(root, filename)

            relative_path = os.path.relpath(
                file_path, input_folder
            )

            try:
                extracted = analyze_file(
                    file_path, relative_path
                )

                translations.extend(extracted)
                file_count += 1

            except Exception as error:
                print(
                    "Xəta:",
                    relative_path,
                    str(error)
                )

    for index, item in enumerate(translations, start=1):
        item["id"] = index

    output = {
        "version": 1,
        "source_folder": os.path.basename(
            os.path.normpath(input_folder)
        ),
        "files_analyzed": file_count,
        "total_texts": len(translations),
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
