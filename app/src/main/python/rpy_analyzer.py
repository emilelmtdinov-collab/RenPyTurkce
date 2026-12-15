
import os
import re
import json
import ast

# Python string formatında yazılmış mətnləri tanıyır.
STRING = r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\''
STRING = STRING.rstrip()

# Ren'Py dialoq sətri.
DIALOGUE_RE = re.compile(
    r'^\s*(?:(?P<speaker>[A-Za-z_]\w*)\s+)?'
    r'(?P<text>' + STRING + r')\s*(?:#.*)?$'
)

# Menu seçimləri.
MENU_RE = re.compile(
    r'^\s*(?P<text>' + STRING + r')\s*:\s*(?:#.*)?$'
)

# Ekranda görünən mətnlər.
SCREEN_RE = re.compile(
    r'^\s*(?P<kind>textbutton|text)\s+'
    r'(?P<text>' + STRING + r')'
)

# Kod və dinamik ifadə göstəriciləri.
CODE_PREFIXES = (
    "define ",
    "default ",
    "init:",
    "init ",
    "python:",
    "python ",
    "layeredimage ",
    "image ",
    "transform ",
    "screen ",
    "label ",
    "style ",
    "class ",
    "def ",
    "return ",
    "if ",
    "elif ",
    "else:",
    "for ",
    "while ",
    "import ",
    "from ",
    "pass",
    "jump ",
    "call ",
    "scene ",
    "show ",
    "hide ",
    "play ",
    "stop ",
    "queue ",
    "voice ",
    "with ",
    "pause",
    "window ",
    "camera ",
    "key ",
    "action ",
    "add ",
    "on ",
    "use ",
    "has ",
    "vbox:",
    "hbox:",
    "grid ",
    "vpgrid ",
    "frame:",
    "text ",
    "textbutton ",
    "button:",
    "input ",
    "imagebutton ",
    "imagemap ",
    "bar ",
    "slider ",
    "hotspot ",
    "hotbar ",
    "timer ",
    "viewport ",
    "fixed:",
    "side ",
    "at ",
    "as ",
    "zorder ",
    "id ",
    "modal ",
    "tag ",
    "variant ",
    "sensitive ",
    "focus_mask ",
    "xpos ",
    "ypos ",
    "xalign ",
    "yalign ",
    "xsize ",
    "ysize ",
    "zoom ",
    "rotate ",
    "alpha ",
    "color ",
    "size ",
    "font ",
    "spacing ",
    "padding ",
    "margin ",
    "align ",
    "anchor ",
    "offset ",
    "crop ",
    "fit ",
    "xzoom ",
    "yzoom ",
)

# Dinamik Ren'Py ifadələri.
DYNAMIC_PATTERN = re.compile(
    r'\[[^\]]+\]'
)

def decode_text(value):
    try:
        result = ast.literal_eval(value)
        return result if isinstance(result, str) else None
    except Exception:
        return None


def get_indent(line):
    return len(line) - len(line.lstrip(" \t"))


def is_code_line(line):

    stripped = line.strip()

    if not stripped:
        return True

    lower = stripped.lower()

    for prefix in CODE_PREFIXES:
        if lower.startswith(prefix):
            return True

    # Dinamik şəkil və dəyişən ifadələri.
    if DYNAMIC_PATTERN.search(stripped):
        return True

    # Python və Ren'Py blokları.
    if stripped.endswith(":"):
        return True

    # Kod funksiyası çağırışları.
    if re.match(r'^[A-Za-z_]\w*\s*\(', stripped):
        return True

    # Dəyişən təyin edilməsi.
    if re.match(r'^[A-Za-z_]\w*\s*=', stripped):
        return True

    return False


def make_item(relative_path, line_number, speaker, original, text_type):

    if original is None:
        return None

    if not original.strip():
        return None

    return {
        "file": relative_path,
        "line": line_number,
        "speaker": speaker,
        "original": original,
        "translated": "",
        "type": text_type
    }


def analyze_file(file_path, relative_path):

    results = []
    menu_indent = None

    with open(
        file_path,
        "r",
        encoding="utf-8-sig"
    ) as f:
        lines = f.readlines()

    for line_number, line in enumerate(lines, 1):

        stripped = line.strip()

        if not stripped:
            continue

        if stripped.startswith("#"):
            continue

        indent = get_indent(line)

        # Menu blokunun başlanması.
        if re.match(r"^\s*menu\s*:", line):
            menu_indent = indent
            continue

        # Menu blokundan çıxış.
        if menu_indent is not None and indent <= menu_indent:
            menu_indent = None

        # Menu seçimləri.
        if menu_indent is not None and indent > menu_indent:

            match = MENU_RE.match(line)

            if match:
                original = decode_text(match.group("text"))

                item = make_item(
                    relative_path,
                    line_number,
                    "",
                    original,
                    "menu"
                )

                if item:
                    results.append(item)

                continue

        # Ekran mətnləri.
        screen_match = SCREEN_RE.match(line)

        if screen_match:

            original = decode_text(
                screen_match.group("text")
            )

            item = make_item(
                relative_path,
                line_number,
                "",
                original,
                "screen_text"
            )

            if item:
                results.append(item)

            continue

        # Kod sətirlərini keç.
        if is_code_line(line):
            continue

        # Adi dialoqlar.
        match = DIALOGUE_RE.match(line)

        if match:

            original = decode_text(
                match.group("text")
            )

            item = make_item(
                relative_path,
                line_number,
                match.group("speaker") or "",
                original,
                "dialogue"
            )

            if item:
                results.append(item)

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
                path,
                input_folder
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

    # Unikal ID-lər.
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

    output_directory = os.path.dirname(output_json)

    if output_directory:
        os.makedirs(
            output_directory,
            exist_ok=True
        )

    with open(
        output_json,
        "w",
        encoding="utf-8"
    ) as f:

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
