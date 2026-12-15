
import os
import re
import json
import ast


# Ren'Py string format
STRING = r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\' '

STRING = STRING.rstrip()


# Dialogue: speaker "text" or standalone narration "text"
DIALOGUE_RE = re.compile(
    r'^\s*(?:(?P<speaker>[A-Za-z_]\w*)\s+)?'
    r'(?P<text>' + STRING + r')\s*(?:#.*)?$'
)

# Menu options
MENU_RE = re.compile(
    r'^\s*(?P<text>' + STRING + r')\s*:\s*(?:#.*)?$'
)

# Screen text
SCREEN_RE = re.compile(
    r'^\s*(?P<kind>textbutton|text)\s+'
    r'(?P<text>' + STRING + r')'
)

# Blocks whose contents are code or image definitions,
# not dialogue.
SKIP_BLOCK_RE = re.compile(
    r'^\s*(?:'
    r'(?:init\s+)?python\b.*:|'
    r'layeredimage\b.*:|'
    r'transform\b.*:|'
    r'style\b.*:'
    r')'
)

# Ren'Py / Python code statements
CODE_PREFIX_RE = re.compile(
    r'^\s*(?:'
    r'define|default|image|return|'
    r'init|python|label|'
    r'layeredimage|transform|style|'
    r'attribute|group|always|'
    r'zoom|xalign|yalign| xpos|ypos|'
    r'if|elif|else|for|while|'
    r'import|from|class|pass|'
    r'with|play|stop|queue|scene|show|hide|'
    r'call|jump|pause|window|'
    r'add|use|viewport|vbox|hbox|'
    r'grid|frame|bar|imagebutton|'
    r'key|timer|on|action|'
    r'python_callback|'
    r')\b'
)

# Assignment or function definition
ASSIGNMENT_RE = re.compile(
    r'^\s*[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*\s*='
)

FUNCTION_RE = re.compile(
    r'^\s*(?:[A-Za-z_]\w*\s+)?'
    r'def\s+[A-Za-z_]\w*\s*\('
)

# Keywords that must never be treated as dialogue speakers
INVALID_SPEAKERS = {
    "return", "define", "default", "image",
    "init", "python", "label", "if", "else",
    "elif", "for", "while", "pass", "class",
    "from", "import", "transform", "layeredimage",
    "attribute", "group", "always", "zoom"
}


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

    if stripped.startswith("#"):
        return True

    if CODE_PREFIX_RE.match(line):
        return True

    if ASSIGNMENT_RE.match(line):
        return True

    if FUNCTION_RE.match(line):
        return True

    # Python-style function call or code expression
    if re.match(r'^\s*[A-Za-z_]\w*\s*\(', line):
        return True

    # Block declarations
    if stripped.endswith(":"):
        return True

    return False


def make_item(relative_path, line_number, speaker, original, item_type):
    if original is None:
        return None

    if not original.strip():
        return None

    return {
        "file": relative_path,
        "line": line_number,
        "speaker": speaker or "",
        "original": original,
        "translated": "",
        "type": item_type
    }


def analyze_file(file_path, relative_path):
    results = []

    menu_indent = None
    skip_block_indent = None

    with open(file_path, "r", encoding="utf-8-sig") as f:
        lines = f.readlines()

    for line_number, line in enumerate(lines, 1):
        if not line.strip():
            continue

        if line.lstrip().startswith("#"):
            continue

        indent = get_indent(line)

        # Handle an active code/image block.
        if skip_block_indent is not None:
            if indent > skip_block_indent:
                continue
            else:
                skip_block_indent = None

        # Start skipping Python, layeredimage, transform or style blocks.
        if SKIP_BLOCK_RE.match(line):
            skip_block_indent = indent
            continue

        # Detect menu block.
        if re.match(r'^\s*menu\s*:', line):
            menu_indent = indent
            continue

        # Leave menu block when indentation returns.
        if menu_indent is not None and indent <= menu_indent:
            menu_indent = None

        # Extract menu options.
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

        # Extract screen text before general code filtering.
        match = SCREEN_RE.match(line)

        if match:
            original = decode_text(match.group("text"))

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

        # Ignore known code statements.
        if is_code_line(line):
            continue

        # Extract dialogue or narration.
        match = DIALOGUE_RE.match(line)

        if match:
            speaker = match.group("speaker") or ""

            if speaker.lower() in INVALID_SPEAKERS:
                continue

            original = decode_text(match.group("text"))

            item = make_item(
                relative_path,
                line_number,
                speaker,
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
            relative = os.path.relpath(path, input_folder)

            try:
                file_results = analyze_file(path, relative)
                translations.extend(file_results)
                file_count += 1

            except Exception as error:
                errors.append({
                    "file": relative,
                    "error": str(error)
                })

    # Assign unique IDs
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

    output_dir = os.path.dirname(output_json)

    if output_dir:
        os.makedirs(output_dir, exist_ok=True)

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
