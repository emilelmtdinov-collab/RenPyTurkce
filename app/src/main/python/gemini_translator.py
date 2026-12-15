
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

Translate the following texts from their original language
into natural Turkish.

IMPORTANT RULES:
1. Translate ONLY the text.
2. Preserve the original meaning.
3. Preserve character names.
4. Preserve placeholders such as [player_name], {i}, {b}, %(name)s.
5. Preserve Ren'Py formatting tags.
6. Do not translate programming commands.
7. Do not add explanations.
8. Return valid JSON only.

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
""" + json.dumps(
        original_data,
        ensure_ascii=False
    )

    payload = {
        "contents": [
            {
                "parts": [
                    {
                        "text": prompt
                    }
                ]
            }
        ],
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

        except Exception:
            raise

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

        total = len(translations)
        completed = 0

        for start in range(0, total, BATCH_SIZE):

            batch = translations[
                start:start + BATCH_SIZE
            ]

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

            for item in batch:

                item_id = str(item.get("id"))

                if item_id in result_map:
                    item["translated"] = result_map[item_id]
                    completed += 1

            # Hər paketdən sonra nəticəni saxla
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

        return {
            "success": True,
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
