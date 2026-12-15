
import json
import os
import time
import urllib.request
import urllib.error
import socket
import re
import traceback

MODEL = "gemini-3.8-flash"

BATCH_SIZE = 1
TIMEOUT = 240
MAX_RETRIES = 5

API_URL = (
    "https://generativelanguage.googleapis.com/v1beta/models/"
    + MODEL
    + ":generateContent"
)


def extract_json(text):
    text = text.strip()

    text = re.sub(r"^```json\s*", "", text)
    text = re.sub(r"^```\s*", "", text)
    text = re.sub(r"\s*```$", "", text)

    return json.loads(text)


def translate_batch(api_key, batch):

    original_data = []

    for item in batch:
        original_data.append({
            "id": item.get("id"),
            "text": item.get("original", ""),
            "type": item.get("type", "dialogue")
        })

    prompt = """
You are a professional Ren'Py visual novel translator.

Translate all provided texts into natural Turkish.

Rules:
1. Preserve original meaning.
2. Preserve character names.
3. Preserve placeholders such as [player_name], {i}, {b}, %(name)s.
4. Preserve Ren'Py formatting tags.
5. Do not translate programming commands.
6. Return every supplied ID exactly once.
7. Do not omit any text.
8. Return valid JSON only.
9. The translated field must never be empty.
10. If the original text is short, translate it appropriately.

Required JSON format:
{
  "translations": [
    {
      "id": 1,
      "translated": "Turkish translation"
    }
  ]
}

Texts:
""" + json.dumps(original_data, ensure_ascii=False)

    payload = {
        "contents": [{
            "parts": [{
                "text": prompt
            }]
        }],
        "generationConfig": {
            "temperature": 0.2,
            "responseMimeType": "application/json",
            "maxOutputTokens": 2048
        }
    }

    data = json.dumps(
        payload,
        ensure_ascii=False
    ).encode("utf-8")

    for attempt in range(MAX_RETRIES):

        request = urllib.request.Request(
            API_URL,
            data=data,
            headers={
                "Content-Type": "application/json",
                "x-goog-api-key": api_key
            },
            method="POST"
        )

        try:

            with urllib.request.urlopen(
                request,
                timeout=TIMEOUT
            ) as response:

                response_data = response.read()

            result = json.loads(
                response_data.decode("utf-8")
            )

            candidates = result.get("candidates", [])

            if not candidates:
                raise Exception(
                    "Gemini cavab qaytarmadı: "
                    + json.dumps(
                        result,
                        ensure_ascii=False
                    )[:1500]
                )

            candidate = candidates[0]

            parts = candidate.get(
                "content", {}
            ).get("parts", [])

            response_text = "".join(
                part.get("text", "")
                for part in parts
            )

            print("GEMINI XAM CAVABI:")
            print(response_text)

            if not response_text.strip():
                raise Exception(
                    "Gemini boş cavab qaytardı."
                )

            parsed = extract_json(response_text)

            print("GEMINI JSON CAVABI:")
            print(
                json.dumps(
                    parsed,
                    ensure_ascii=False
                )
            )

            return parsed

        except urllib.error.HTTPError as e:

            error_body = e.read().decode(
                "utf-8",
                errors="replace"
            )

            if (
                e.code in (408, 429)
                or e.code >= 500
            ) and attempt < MAX_RETRIES - 1:

                wait_time = min(
                    5 * (2 ** attempt),
                    60
                )

                print(
                    "HTTP xətası:",
                    e.code,
                    "Yenidən cəhd:",
                    attempt + 1
                )

                time.sleep(wait_time)
                continue

            raise Exception(
                "HTTP xətası "
                + str(e.code)
                + ": "
                + error_body[:1500]
            )

        except (
            TimeoutError,
            socket.timeout,
            urllib.error.URLError
        ) as e:

            if attempt < MAX_RETRIES - 1:

                wait_time = min(
                    5 * (2 ** attempt),
                    60
                )

                print(
                    "Bağlantı problemi. Yenidən cəhd:",
                    attempt + 1
                )

                time.sleep(wait_time)
                continue

            raise Exception(
                "Bağlantı vaxtı bitdi: " + str(e)
            )

    raise Exception("Tərcümə uğursuz oldu.")


def save_translation(data, output_path):

    temp_path = output_path + ".tmp"

    with open(
        temp_path,
        "w",
        encoding="utf-8"
    ) as file:

        json.dump(
            data,
            file,
            ensure_ascii=False,
            indent=2
        )

    os.replace(temp_path, output_path)


def translate_file(api_key, input_path, output_path):

    if not api_key:
        return {
            "success": False,
            "error": "Gemini API açarı daxil edilməyib."
        }

    if not os.path.exists(input_path):
        return {
            "success": False,
            "error": "translation.json faylı tapılmadı."
        }

    try:

        with open(
            input_path,
            "r",
            encoding="utf-8"
        ) as file:

            data = json.load(file)

        translations = data.get("translations", [])

        if not translations:
            return {
                "success": False,
                "error": "Tərcümə ediləcək mətn tapılmadı."
            }

        ids = [
            str(item.get("id"))
            for item in translations
        ]

        if len(ids) != len(set(ids)):
            return {
                "success": False,
                "error": "Təkrarlanan mətn ID-si aşkarlandı."
            }

        # Əvvəlki tərcümələri oxu
        previous_map = {}

        if os.path.exists(output_path):

            try:

                with open(
                    output_path,
                    "r",
                    encoding="utf-8"
                ) as file:

                    previous = json.load(file)

                previous_items = previous.get(
                    "translations",
                    []
                )

                previous_map = {
                    str(item.get("id")): item.get("translated", "")
                    for item in previous_items
                    if isinstance(
                        item.get("translated"),
                        str
                    ) and item.get("translated").strip()
                }

            except Exception:
                print("Əvvəlki nəticə oxunmadı.")

        # Əvvəlki tərcümələri bərpa et
        for item in translations:

            item_id = str(item.get("id"))

            if item_id in previous_map:
                item["translated"] = previous_map[item_id]

        total = len(translations)

        pending = [
            item for item in translations
            if not item.get("translated")
        ]

        completed = total - len(pending)

        print("Ümumi mətn:", total)
        print("Hazır tərcümə:", completed)
        print("Qalan mətn:", len(pending))

        # Tərcümə prosesi
        for item in pending:

            result = translate_batch(
                api_key,
                [item]
            )

            translated_items = result.get(
                "translations",
                []
            )

            if len(translated_items) != 1:
                raise Exception(
                    "Gemini düzgün sayda tərcümə qaytarmadı."
                )

            translated_item = translated_items[0]

            if str(
                translated_item.get("id")
            ) != str(item.get("id")):

                raise Exception(
                    "Gemini ID-ni dəyişdi: "
                    + str(item.get("id"))
                )

            translated = translated_item.get(
                "translated",
                ""
            )

            if (
                not isinstance(translated, str)
                or not translated.strip()
            ):

                raise Exception(
                    "Boş tərcümə alındı. ID: "
                    + str(item.get("id"))
                )

            item["translated"] = translated

            completed += 1

            # Hər mətndən sonra yadda saxla
            save_translation(
                data,
                output_path
            )

            print(
                "Tərcümə:",
                completed,
                "/",
                total
            )

            time.sleep(1)

        return {
            "success": completed == total,
            "total": total,
            "completed": completed,
            "output": output_path
        }

    except Exception as e:

        traceback.print_exc()

        return {
            "success": False,
            "error": str(e)
        }


def translate(api_key, cache_dir):

    input_path = os.path.join(
        cache_dir,
        "translation.json"
    )

    output_path = os.path.join(
        cache_dir,
        "translation_translated.json"
    )

    return translate_file(
        api_key,
        input_path,
        output_path
    )
