
import os
import re
import json
import ast
import sys
import traceback


# =========================================================
# RENPY TURKCE PRO - RPY TEXT ANALYZER
# =========================================================

VERSION = 1

STRING_LITERAL_RE = re.compile(
    r"""(?P<literal>"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')"""
)

DIALOGUE_RE = re.compile(
    r"""^\s*(?:(?P<speaker>[A-Za-z_]\w*)\s+)?(?P<literal>"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')\s*(?:#.*)?$"""
)

SCREEN_LINE_RE = re.compile(
    r"""^\s*(?P<kind>text|textbutton|label|button)\s+(?P<rest>.+?)\s*$"""
)

MENU_RE = re.compile(r"^\s*menu\s*:")

SCREEN_RE = re.compile(r"^\s*screen\s+[^:]+:")

SKIP_BLOCK_RE = re.compile(
    r"^\s*(?:"
    r"init\s+python(?:\s+\w+)?|"
    r"python(?:\s+\w+)?|"
    r"style\s+\w+|"
    r"transform\s+\w+|"
    r"layeredimage\s+\w+"
    r")\s*:"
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
    "text",
    "textbutton",
    "button",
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
    "default",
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

ASSET_EXTENSIONS = (
    ".png",
    ".jpg",
    ".jpeg",
    ".webp",
    ".gif",
    ".bmp",
    ".avif",
    ".ogg",
    ".mp3",
    ".wav",
    ".mp4",
    ".webm",
    ".ttf",
    ".otf",
    ".rpy",
    ".rpyc",
    ".rpa",
)

ASSET_PATH_RE = re.compile(
    r"""(?:[/\\]|(?:\.png|\.jpg|\.jpeg|\.webp|\.gif|\.bmp|\.ogg|\.mp3|\.wav|\.mp4|\.webm|\.ttf|\.otf|\.rpyc?|\.rpa))""",
    re.IGNORECASE
)

PLACEHOLDER_RE = re.compile(
    r"\[[^\]]*\]|\{[^{}]*\}"
)

CODE_PREFIX_RE = re.compile(
    r"^\s*(?:"
    r"define|default|image|transform|style|init|"
    r"python|screen|label|layeredimage|translate|"
    r"play|queue|stop|scene|show|hide|jump|call|"
    r"return|if|elif|else|while|for|pass|"
    r"import|from|class|def|"
    r"config\.|persistent\.|renpy\.|"
    r")\b"
)


# =========================================================
# BASIC FUNCTIONS
# =========================================================

def get_indent(line):
    return len(line) - len(line.lstrip())


def decode_text(literal):
    """
    Python string literal-ni oxuyur.
    Escape simvollarini qoruyaraq normal metne cevirir.
    """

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
    """
    Yalniz RenPy deyisenlerinden ibaret metnleri
    tercume siyahisindan cixarir.
    """

    cleaned = PLACEHOLDER_RE.sub("", text)
    cleaned = cleaned.strip()

    return not has_letters(cleaned)


def is_asset_path(text):
    text = text.strip()

    if ASSET_PATH_RE.search(text):
        return True

    if "/" in text or "\\" in text:
        return True

    return False


def is_technical_name(text):
    """
    chester_arms_labcoat, lukas_body kimi
    texniki adlari filtrləyir.
    """

    text = text.strip()

    if not text:
        return True

    if "_" in text and not any(char.isspace() for char in text):
        return True

    if re.fullmatch(r"[A-Za-z0-9_.-]+", text):
        if not any(char.isspace() for char in text):
            if not re.search(r"[.!?]", text):
                return True

    return False


def is_translatable_text(text):
    """
    Tercumeye yararli metn olub-olmadigini yoxlayir.
    """

    if not isinstance(text, str):
        return False

    text = text.strip()

    if not text:
        return False

    # Yalniz deyisenler ve simvollar
    if is_placeholder_only(text):
        return False

    # Sekil, audio ve diger fayl yolları
    if is_asset_path(text):
        return False

    # Texniki adlar
    if is_technical_name(text):
        return False

    # RenPy kodu
    if text in ('return ""', 'return'):
        return False

    if not has_letters(text):
        return False

    return True


# =========================================================
# TRANSLATION ITEM
# =========================================================

def make_item(file_path, line_number, speaker, original, text_type):

    original = original.strip()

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

    match = SCREEN_LINE_RE.match(line)

    if not match:
        return None

    rest = match.group("rest").strip()

    # text _("Hello") formasini de destekle
    if rest.startswith("_("):
        start = rest.find("(") + 1
        rest = rest[start:].lstrip()

    string_match = STRING_LITERAL_RE.match(rest)

    if not string_match:
        return None

    literal = string_match.group("literal")

    return decode_text(literal)


# =========================================================
# FILE ANALYZER
# =========================================================

def analyze_file(file_path, source_folder):

    results = []

    relative_path = os.path.relpath(
        file_path,
        source_folder
    ).replace("\\", "/")

    try:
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

            indent = get_indent(line)

            # ---------------------------------------------
            # SKIP BLOCK CONTROL
            # ---------------------------------------------

            if skip_indent is not None:

                if indent > skip_indent:
                    continue

                skip_indent = None

            skip_match = SKIP_BLOCK_RE.match(line)

            if skip_match:
                skip_indent = indent
                continue

            # ---------------------------------------------
            # SCREEN BLOCK CONTROL
            # ---------------------------------------------

            if screen_indent is not None:

                if indent <= screen_indent:
                    screen_indent = None

            if SCREEN_RE.match(line):
                screen_indent = indent
                continue

            # ---------------------------------------------
            # SCREEN TEXT
            # ---------------------------------------------

            if screen_indent is not None:

                screen_text = extract_screen_text(line)

                if screen_text is not None:

                    item = make_item(
                        relative_path,
                        line_number,
                        "",
                        screen_text,
                        "screen_text"
                    )

                    if item:
                        results.append(item)

                continue

            # ---------------------------------------------
            # MENU BLOCK CONTROL
            # ---------------------------------------------

            if menu_indent is not None:

                if indent <= menu_indent:
                    menu_indent = None

            if MENU_RE.match(line):
                menu_indent = indent
                continue

            # ---------------------------------------------
            # IGNORE CODE LINES
            # ---------------------------------------------

            if CODE_PREFIX_RE.match(line):
                continue

            # ---------------------------------------------
            # DIALOGUE AND MENU EXTRACTION
            # ---------------------------------------------

            match = DIALOGUE_RE.match(line)

            if not match:
                continue

            speaker = match.group("speaker") or ""

            if speaker.lower() in INVALID_SPEAKERS:
                continue

            original = decode_text(
                match.group("literal")
            )

            if menu_indent is not None:
                text_type = "menu"
            elif speaker:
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

    except Exception:
        raise

    return results


# =========================================================
# FOLDER ANALYZER
# =========================================================

def analyze_folder(source_folder, output_json=None):

    all_translations = []
    errors = []

    files_analyzed = 0

    if not os.path.isdir(source_folder):
        raise FileNotFoundError(
            "Source folder not found: " + source_folder
        )

    for root, dirs, files in os.walk(source_folder):

        # Gereksiz qovluqlari kec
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

            file_path = os.path.join(root, filename)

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

    # ---------------------------------------------
    # DUPLICATE FILTER
    # ---------------------------------------------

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

    # ---------------------------------------------
    # ADD IDS
    # ---------------------------------------------

    for index, item in enumerate(
        unique_translations,
        start=1
    ):
        item["id"] = index

    # ---------------------------------------------
    # JSON RESULT
    # ---------------------------------------------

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

    # ---------------------------------------------
    # SAVE JSON
    # ---------------------------------------------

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
    print("----------------------------")
    print("Analiz edilen RPY dosyalari:", files_analyzed)
    print("Tapilan metinler:", len(unique_translations))
    print("Xetalar:", len(errors))
    print("JSON fayli:", output_json)

    return result


# =========================================================
# COMMAND LINE SUPPORT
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
