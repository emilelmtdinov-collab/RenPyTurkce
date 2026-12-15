
import json
import os
import time
import urllib.request
import urllib.error
import socket
import re
import traceback

MODEL = "gemini-3.8-flash"

BATCH_SIZE = 5
TIMEOUT = 120
MAX_RETRIES = 3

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
1. Preserve the original meaning.
2. Preserve character names.
3. Preserve placeholders such as [player_name], {i}, {b}, %(name)s.
4. Preserve Ren'Py formatting tags.
5. Do not translate programming commands.
6. Return every supplied ID exactly once.
7. Do not omit any text.
8. Return valid JSON only.

Required format:
{
  "translations": [
    {
      "id": 1,
      "translated": "Turkish translation"
    }
  ]
}

Texts:
""" + json.dumps(
        original_data,
        ensure_ascii=False
    )

    payload = {
        "contents": [{
            "parts": [{
                "text": prompt
            }]
        }],
        "generationConfig": {
            "temperature": 0.2,
            "responseMimeType": "application/json",
            "maxOutputTokens": 8192
        }
    }

    data = json.dumps(
        payload,
        ensure_ascii=False
    ).encode("utf-8")

    request = urllib.request.Request(
        API_URL,
        data=data,
        headers={
            "Content-Type": "application/json",
            "x-goog-api-key": api_key
        },
        method="POST"
    )

    for attempt in range(MAX_RETRIES):

        try:
            with urllib.request.urlopen(
                request,
                timeout=TIMEOUT
            ) as response:

                result = json.loads(
                    response.read().decode("utf-8")
                )

            candidates = result.get("candidates", [])

            if not candidates:
                raise Exception(
                    "Gemini cavab qaytarmadı."
                )

            parts = candidates[0].get(
                "content", {}
            ).get("parts", [])

            if not parts:
                raise Exception(
                    "Gemini cavabında mətn yoxdur."
                )

            response_text = parts[0].get("text", "")

            return extract_json(response_text)

        except urllib.error.HTTPError as e:

            error_body = e.read().decode(
                "utf-8",
                errors="replace"
            )

            if e.code == 429 or e.code >= 500:
                if attempt < MAX_RETRIES - 1:
                    time.sleep(3 * (attempt + 1))
                    continue

            raise Exception(
                "HTTP xətası "
                + str(e.code)
                + ": "
                + error_body[:1000]
            )

        except (
            TimeoutError,
            socket.timeout,
            urllib.error.URLError
        ) as e:

            if attempt < MAX_RETRIES - 1:
                time.sleep(3 * (attempt + 1))
                continue

            raise Exception(
                "Bağlantı vaxtı bitdi: " + str(e)
            )

    raise Exception("Tərcümə uğursuz oldu.")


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

        # Əvvəlki tərcümələri yüklə
        if os.path.exists(output_path):

            with open(
                output_path,
                "r",
                encoding="utf-8"
            ) as file:

                previous = json.load(file)

            previous_items = previous.get(
                "translations", []
            )

            previous_map = {
                str(item.get("id")): item.get("translated", "")
                for item in previous_items
                if item.get("translated")
            }

        else:
            previous_map = {}

        # Əvvəlki nəticələri saxla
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

        # Tərcümə üçün paketlər
        for start in range(0, len(pending), BATCH_SIZE):

            batch = pending[start:start + BATCH_SIZE]

            result = translate_batch(
                api_key,
                batch
            )

            translated_items = result.get(
                "translations", []
            )

            result_map = {
                str(item.get("id")): item.get("translated", "")
                for item in translated_items
            }

            expected_ids = {
                str(item.get("id"))
                for item in batch
            }

            returned_ids = set(result_map.keys())

            if expected_ids != returned_ids:
                raise Exception(
                    "Gemini bəzi mətnləri buraxdı və ya ID-ləri dəyişdi."
                )

            for item in batch:

                item_id = str(item.get("id"))
                translated = result_map[item_id]

                if not isinstance(translated, str) or not translated.strip():
                    raise Exception(
                        "Boş tərcümə alındı. ID: " + item_id
                    )

                item["translated"] = translated

            completed = sum(
                1 for item in translations
                if item.get("translated")
            )

            # Hər paketdən sonra yadda saxla
            with open(
                output_path,
                "w",
                encoding="utf-8"
            ) as file:

                json.dump(
                    data,
                    file,
                    ensure_ascii=False,
                    indent=2
                )

            print(
                "Tərcümə: "
                + str(completed)
                + "/"
                + str(total)
            )

            time.sleep(1)

        completed = sum(
            1 for item in translations
            if item.get("translated")
        )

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
