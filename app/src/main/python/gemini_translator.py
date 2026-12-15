
import json
import os
import re
import urllib.request
import urllib.error


MODEL = "gemini-3.8-flash"

API_URL = (
    "https://generativelanguage.googleapis.com/"
    "v1beta/models/" + MODEL + ":generateContent"
)

BATCH_SIZE = 20


def call_gemini(api_key, batch):

    payload = {
        "task": "translate",
        "target_language": "Turkish",
        "items": [
            {
                "id": item["id"],
                "text": item["original"],
                "type": item.get("type", "dialogue"),
                "speaker": item.get("speaker", "")
            }
            for item in batch
        ]
    }

    prompt = """
You are a professional video game translator.

Translate all supplied Ren'Py game dialogue into natural Turkish.

Rules:
1. Translate into Turkish, not Azerbaijani.
2. Preserve the meaning and personality of each character.
3. Keep names unchanged.
4. Never translate variable names or code.
5. Preserve placeholders such as [player_name], {name},
   %(name)s and \\n.
6. Preserve formatting symbols.
7. Return every supplied ID exactly once.
8. Do not add explanations.
9. Do not omit any item.
10. Return valid JSON only.

Required output format:
{
  "translations": [
    {
      "id": 1,
      "translated": "Turkish translation"
    }
  ]
}

Input:
""" + json.dumps(payload, ensure_ascii=False)

    request_data = {
        "contents": [
            {
                "role": "user",
                "parts": [
                    {"text": prompt}
                ]
            }
        ],
        "generationConfig": {
            "temperature": 0.2,
            "responseMimeType": "application/json"
        }
    }

    encoded = json.dumps(
        request_data,
        ensure_ascii=False
    ).encode("utf-8")

    request = urllib.request.Request(
        API_URL,
        data=encoded,
        headers={
            "Content-Type": "application/json",
            "x-goog-api-key": api_key
        },
        method="POST"
    )

    try:
        with urllib.request.urlopen(
            request,
            timeout=120
        ) as response:
            result = json.loads(
                response.read().decode("utf-8")
            )

    except urllib.error.HTTPError as error:
        message = error.read().decode(
            "utf-8", errors="replace"
        )
        raise Exception(
            "Gemini API HTTP xətası "
            + str(error.code)
            + ": "
            + message[:1500]
        )

    except Exception as error:
        raise Exception(
            "Gemini bağlantı xətası: " + str(error)
        )

    try:
        response_text = (
            result["candidates"][0]
            ["content"]["parts"][0]["text"]
        )

        response_text = response_text.strip()

        response_text = re.sub(
            r"^```(?:json)?\s*",
            "",
            response_text
        )

        response_text = re.sub(
            r"\s*```$",
            "",
            response_text
        )

        parsed = json.loads(response_text)

        return parsed["translations"]

    except Exception as error:
        raise Exception(
            "Gemini cavabı JSON formatında oxunmadı: "
            + str(error)
        )


def save_json(data, output_path):

    temporary_path = output_path + ".tmp"

    with open(
        temporary_path,
        "w",
        encoding="utf-8"
    ) as file:
        json.dump(
            data,
            file,
            ensure_ascii=False,
            indent=2
        )

    os.replace(
        temporary_path,
        output_path
    )


def translate_file(
    input_path,
    output_path,
    api_key
):

    if not api_key or not api_key.strip():
        raise ValueError("Gemini API açarı daxil edilməyib.")

    if not os.path.isfile(input_path):
        raise FileNotFoundError(
            "translation.json tapılmadı."
        )

    with open(
        input_path,
        "r",
        encoding="utf-8"
    ) as file:
        data = json.load(file)

    translations = data.get("translations", [])

    total = len(translations)

    if total == 0:
        raise ValueError("Tərcümə ediləcək mətn yoxdur.")

    completed = 0
    failed_batches = []

    # Əvvəlki tərcümələr varsa, onları saxla.
    for start in range(0, total, BATCH_SIZE):

        batch = translations[
            start:start + BATCH_SIZE
        ]

        pending = [
            item for item in batch
            if not item.get("translated", "").strip()
        ]

        if not pending:
            completed += len(batch)
            continue

        try:
            translated_items = call_gemini(
                api_key,
                pending
            )

            translated_map = {}

            for item in translated_items:
                translated_map[str(item["id"])] = (
                    item.get("translated", "")
                )

            for item in pending:

                translated = translated_map.get(
                    str(item["id"])
                )

                if not isinstance(translated, str):
                    raise ValueError(
                        "ID üçün tərcümə tapılmadı: "
                        + str(item["id"])
                    )

                if not translated.strip():
                    raise ValueError(
                        "Boş tərcümə: "
                        + str(item["id"])
                    )

            for item in pending:
                item["translated"] = translated_map[
                    str(item["id"])
                ]

        except Exception as error:

            failed_batches.append({
                "start": start,
                "error": str(error)
            })

            # Uğurlu əvvəlki qrupları saxla.
            save_json(data, output_path)

            return {
                "success": False,
                "total": total,
                "completed": sum(
                    1 for item in translations
                    if item.get("translated", "").strip()
                ),
                "failed_batches": failed_batches,
                "output": output_path,
                "error": str(error)
            }

        completed += len(batch)

        # Hər qrupdan sonra yadda saxla.
        save_json(data, output_path)

    return {
        "success": True,
        "total": total,
        "completed": completed,
        "failed_batches": [],
        "output": output_path,
        "error": ""
    }
