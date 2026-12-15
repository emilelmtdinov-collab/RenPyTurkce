import os
import re
import json
import ast
import sys
import traceback


# =========================================================
# RENPY TURKCE PRO - TEXT ANALYZER
# =========================================================

VERSION = 1

# Ren'Py deyisenleri
PLACEHOLDER_RE = re.compile(
    r"\[[^\]]*\]|\{[^{}]*\}"
)

# Fayl uzantilari
ASSET_EXTENSIONS = (
    ".png", ".jpg", ".jpeg", ".webp",
    ".gif", ".bmp", ".avif",
    ".ogg", ".mp3", ".wav",
    ".mp4", ".webm",
    ".ttf", ".otf",
    ".rpy", ".rpyc", ".rpa"
)

# Fayl yolu
ASSET_PATH_RE = re.compile(
    r"""(?:[/\\]|\.png\b|\.jpg\b|\.jpeg\b|\.webp\b|
    \.gif\b|\.bmp\b|\.ogg\b|\.mp3\b|\.wav\b|
    \.mp4\b|\.webm\b|\.ttf\b|\.otf\b|
    \.rpyc?\b|\.rpa\b)""",
    re.IGNORECASE | re.VERBOSE
)

# Kod bloklari
SKIP_BLOCK_RE = re.compile(
    r"^\s*(?:"
    r"init\s+(?:-\d+\s+)?python|"
    r"python(?:\s+\w+)?|"
    r"style\s+\w+|"
    r"transform\s+\w+|"
    r"layeredimage\s+\w+"
    r")\s*:"
)

# Screen baslangici
SCREEN_RE = re.compile(
    r"^\s*screen\s+[^:]+:"
)

# Menu baslangici
MENU_RE = re.compile(
    r"^\s*menu(?:\s+.*)?:"
)

# Dialog
DIALOGUE_RE = re.compile(
    r"""^\s*
    (?:(?P<speaker>[A-Za-z_]\w*)\s+)?
    (?P<literal>"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')
    \s*$
    """,
    re.VERBOSE
)

# Menu secimi
MENU_CHOICE_RE = re.compile(
    r"""^\s*
    (?P<literal>"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')
    \s*:
    """
)

# Screen daxilindeki sabit metnler
SCREEN_TEXT_RE = re.compile(
    r"""^\s*
    (?:text|textbutton|label|button)
    \s+
    (?P<literal>"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')
    """
)

# text _("Hello") formasi
SCREEN_TRANSLATABLE_RE = re.compile(
    r"""^\s*
    (?:text|textbutton|label|button)
    \s+_\(
    \s*(?P<literal>"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')
    \s*\)
    """
)

# Screen daxilinde deyisenler
SCREEN_VARIABLE_RE = re.compile(
    r"""^\s*
    (?:text|textbutton|label|button)
    \s+
    (?:who|what|[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*)
    \s+
    (?:id|style|xpos|ypos|xalign|yalign|color|size|action|at)\b
    """
)

# Kod kimi baslayan setirler
CODE_PREFIX_RE = re.compile(
    r"^\s*(?:"
    r"define\b|default\b|image\b|transform\b|style\b|"
    r"init\b|python\b|screen\b|label\b|layeredimage\b|"
    r"translate\b|play\b|queue\b|stop\b|scene\b|"
    r"show\b|hide\b|jump\b|call\b|return\b|"
    r"if\b|elif\b|else\b|while\b|for\b|pass\b|"
    r"import\b|from\b|class\b|def\b|"
    r"config\.|persistent\.|renpy\."
    r")"
)

INVALID_SPEAKERS = {
    "style_prefix",
    "id",
    "tag",
    "at",
    "modal",
    "zorder",
    "variant",
    "style",
    "xpos",
    "ypos",
    "xalign",
    "yalign",
    "align",
    "anchor",
    "size",
    "color",
    "background",
    "foreground",
    "action",
    "hover",
    "selected",
    "sensitive",
    "default",
    "value",
    "range",
    "bar",
    "input",
    "key",
    "timer",
    "use",
    "add",
    "voice",
    "play",
    "stop",
    "queue",
    "scene",
    "show",
    "hide",
    "image",
    "define",
    "return",
    "jump",
    "call",
    "if",
    "elif",
    "while",
    "for",
    "pass",
    "init",
    "python",
}


# =========================================================
# STRING FUNCTIONS
# =========================================================

def decode_text(literal):

    try:
        value = ast.literal_eval(literal)

        if isinstance(value, str):
            return value

    except Exception:
        pass

    if len(literal) >= 2:
        return literal[1:-1]

    return literal


def has_letters(text):

    return any(char.isalpha() for char in text)


def is_placeholder_only(text):

    cleaned = PLACEHOLDER_RE.sub("", text)

    return not has_letters(cleaned)


def is_asset_path(text):

    text = text.strip()

    if ASSET_PATH_RE.search(text):
        return True

    if "/" in text or "\\" in text:
        return True

    return False


def is_translatable_text(text):

    if not isinstance(text, str):
        return False

    text = text.strip()

    if not text:
        return False

    # Yalniz deyisen ve simvollar
    if is_placeholder_only(text):
        return False

    # Fayl yollarini kec
    if is_asset_path(text):
        return False

    # Herf yoxdursa tercume etme
    if not has_letters(text):
        return False

    return True


# =========================================================
# ITEM CREATOR
# =========================================================


def make_item(
    file_path,
    line_number,
    speaker,
    original,
    text_type
):
    if not is_translatable_text(original):
        return None

    return {
        "file": file_path.replace("\\", "/"),
        "line": line_number,
        "speaker": speaker,
        "original": original,
        "translated": "",
        "type": text_type
    }


    if not is_translatable_text(original):
        return None

    return {
        "file": file_path.replace("\\", "/"),
        "line": line_number,
        "speaker": speaker,
        "original": original,
        "translated": original,
        "type": text_type
    }


# =========================================================
# SCREEN TEXT EXTRACTION
# =========================================================

def extract_screen_text(line):

    line = line.strip()

    # text who / text what kimi deyisenler
    if SCREEN_VARIABLE_RE.match(line):
        return None

    # text _("Hello")
    match = SCREEN_TRANSLATABLE_RE.match(line)

    if match:
        return decode_text(match.group("literal"))

    # text "Hello"
    match = SCREEN_TEXT_RE.match(line)

    if match:
        return decode_text(match.group("literal"))

    # text Speed kimi dırnaqsız kodlar kecilir
    return None


# =========================================================
# FILE ANALYZER
# =========================================================

def analyze_file(file_path, source_folder):

    results = []

    relative_path = os.path.relpath(
        file_path,
        source_folder
    ).replace("\\", "/")

    with open(
        file_path,
        "r",
        encoding="utf-8-sig",
        errors="replace"
    ) as file:

        lines = file.readlines()

    screen_indent = None
    menu_indent = None
    skip_indent = None

    for index, line in enumerate(lines):

        line_number = index + 1
        stripped = line.strip()

        if not stripped:
            continue

        if stripped.startswith("#"):
            continue

        indent = len(line) - len(line.lstrip())

        # -------------------------------------------------
        # SKIP BLOCK
        # -------------------------------------------------

        if skip_indent is not None:

            if indent > skip_indent:
                continue

            skip_indent = None

        if SKIP_BLOCK_RE.match(line):

            skip_indent = indent
            continue

        # -------------------------------------------------
        # SCREEN BLOCK
        # -------------------------------------------------

        if screen_indent is not None:

            if indent <= screen_indent:
                screen_indent = None

        if SCREEN_RE.match(line):

            screen_indent = indent
            continue

        if screen_indent is not None:

            original = extract_screen_text(line)

            if original is not None:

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

        # -------------------------------------------------
        # MENU BLOCK
        # -------------------------------------------------

        if menu_indent is not None:

            if indent <= menu_indent:
                menu_indent = None

        if MENU_RE.match(line):

            menu_indent = indent
            continue

        if menu_indent is not None:

            choice_match = MENU_CHOICE_RE.match(line)

            if choice_match:

                original = decode_text(
                    choice_match.group("literal")
                )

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

        # -------------------------------------------------
        # CODE FILTER
        # -------------------------------------------------

        if CODE_PREFIX_RE.match(line):
            continue

        # -------------------------------------------------
        # DIALOGUE
        # -------------------------------------------------

        match = DIALOGUE_RE.match(line)

        if not match:
            continue

        speaker = match.group("speaker") or ""

        if speaker.lower() in INVALID_SPEAKERS:
            continue

        original = decode_text(
            match.group("literal")
        )

        if speaker:
            text_type = "dialogue"
        else:
            text_type = "narration"

        item = make_item(
            relative_path,
            line_number,
            speaker,
            original,
            text_type
        )

        if item:
            results.append(item)

    return results


# =========================================================
# FOLDER ANALYZER
# =========================================================

def analyze_folder(source_folder, output_json=None):

    if not os.path.isdir(source_folder):

        raise FileNotFoundError(
            "Source folder not found: " + source_folder
        )

    all_translations = []
    errors = []

    files_analyzed = 0

    for root, dirs, files in os.walk(source_folder):

        dirs[:] = [
            directory for directory in dirs
            if directory not in (
                "__pycache__",
                ".git",
                ".idea"
            )
        ]

        for filename in files:

            if not filename.lower().endswith(".rpy"):
                continue

            file_path = os.path.join(
                root,
                filename
            )

            try:

                extracted = analyze_file(
                    file_path,
                    source_folder
                )

                all_translations.extend(extracted)

                files_analyzed += 1

            except Exception as error:

                errors.append({
                    "file": os.path.relpath(
                        file_path,
                        source_folder
                    ).replace("\\", "/"),
                    "error": str(error),
                    "traceback": traceback.format_exc()
                })

    # -----------------------------------------------------
    # DUPLICATE FILTER
    # -----------------------------------------------------

    unique_translations = []
    seen = set()

    for item in all_translations:

        key = (
            item["file"],
            item["line"],
            item["original"],
            item["type"]
        )

        if key in seen:
            continue

        seen.add(key)

        unique_translations.append(item)

    # -----------------------------------------------------
    # ADD IDS
    # -----------------------------------------------------

    for index, item in enumerate(
        unique_translations,
        start=1
    ):

        item["id"] = index

    # -----------------------------------------------------
    # JSON RESULT
    # -----------------------------------------------------

    result = {
        "version": VERSION,
        "source_folder": os.path.basename(
            os.path.normpath(source_folder)
        ),
        "files_analyzed": files_analyzed,
        "total_texts": len(unique_translations),
        "errors": errors,
        "translations": unique_translations
    }

    # -----------------------------------------------------
    # SAVE JSON
    # -----------------------------------------------------

    if output_json is None:

        output_json = os.path.join(
            source_folder,
            "translation_data.json"
        )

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
    ) as file:

        json.dump(
            result,
            file,
            ensure_ascii=False,
            indent=2
        )

    print("JSON ANALIZI TAMAMLANDI")
    print("------------------------------")
    print("Analiz edilen RPY fayllari:", files_analyzed)
    print("Tapilan metinler:", len(unique_translations))
    print("Xetalar:", len(errors))
    print("JSON fayli:", output_json)

    return result


# =========================================================
# COMMAND LINE
# =========================================================

if __name__ == "__main__":

    if len(sys.argv) < 2:

        print(
            "Istifade: python rpy_analyzer.py "
            "SOURCE_FOLDER [OUTPUT_JSON]"
        )

        sys.exit(1)

    source_folder = sys.argv[1]

    output_json = None

    if len(sys.argv) >= 3:
        output_json = sys.argv[2]

    analyze_folder(
        source_folder,
        output_json
    )
