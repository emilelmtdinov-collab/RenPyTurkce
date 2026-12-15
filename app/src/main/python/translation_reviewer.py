
import json
import re
import urllib.request
import urllib.error
import socket
import time

MODEL = "gemini-3.8-flash"

API_URL = (
    "https://generativelanguage.googleapis.com/v1beta/models/"
    + MODEL
    + ":generateContent"
)

TIMEOUT = 120
MAX_RETRIES = 3


def extract_placeholders(text):
    patterns = [
        r"\[[^\]\r\n]*\]",
        r"\{[^{}\r\n]*\}",
        r"%\([^)]+\)[a-zA-Z]",
        r"%[sdif]",
        r"%%"
    ]

    found = []

    for pattern in patterns:
        found.extend(re.findall(pattern, text or ""))

    return sorted(found)


def call_gemini(api_key, prompt):
    payload = {
        "contents": [
            {
                "parts": [
                    {"text": prompt}
                ]
            }
        ],
        "generationConfig": {
            "temperature": 0.15,
            "responseMimeType": "application/json",
            "maxOutputTokens": 4096
        }
    }

    data = json.dumps(payload).encode("utf-8")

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

            return result["candidates"][0]["content"]["parts"][0]["text"]

        except urllib.error.HTTPError as error:
            message = error.read().decode(
                "utf-8", errors="replace"
            )

            if error.code == 429 or error.code >= 500:
                if attempt < MAX_RETRIES - 1:
                    time.sleep(2 ** attempt)
                    continue

            raise Exception(
                "Gemini HTTP " + str(error.code) + ": " + message
            )

        except (
            urllib.error.URLError,
            socket.timeout,
            TimeoutError
        ) as error:
            if attempt < MAX_RETRIES - 1:
                time.sleep(2 ** attempt)
                continue

            raise Exception(
                "Bağlantı hatası: " + str(error)
            )

    raise Exception("Gemini yanıt vermedi.")


def review_batch(api_key, items):
    if not items:
        return []

    prompt_data = []

    for item in items:
        prompt_data.append({
            "id": item.get("id"),
            "speaker": item.get("speaker", ""),
            "type": item.get("type", ""),
            "original": item.get("original", ""),
            "translated": item.get("translated", "")
        })

    prompt = """
You are a professional English-to-Turkish visual novel localization editor.

Review and correct the Turkish translations.

IMPORTANT RULES:

1. Preserve the exact meaning of the English original.
2. Write natural, fluent and grammatically correct Turkish.
3. Do not translate word-for-word when it sounds unnatural.
4. Preserve character personality and dialogue style.
5. Preserve hesitation, stuttering, pauses and unfinished sentences.
6. Preserve names, places and fictional terminology.
7. Do not add information that does not exist in the original.
8. Keep narration and dialogue appropriate to their type.
9. Preserve all Ren'Py placeholders and formatting tokens exactly.
10. Do not translate code, variables or formatting tokens.
11. Do not change IDs.
12. Correct only the translated text.
13. Return every input ID exactly once.
14. Return valid JSON only.

Return this structure:

{
  "translations": [
    {
      "id": 1,
      "translated": "Corrected Turkish text"
    }
  ]
}

TEXTS TO REVIEW:

""" + json.dumps(
        prompt_data,
        ensure_ascii=False
    )

    raw = call_gemini(api_key, prompt)

    result = json.loads(raw)

    translations = result.get("translations", [])

    original_map = {
        str(item.get("id")): item
        for item in items
    }

    corrected_map = {}

    for entry in translations:
        item_id = str(entry.get("id"))

        if item_id not in original_map:
            continue

        new_text = entry.get("translated")

        if not isinstance(new_text, str):
            continue

        original_item = original_map[item_id]

        old_text = original_item.get("translated", "")
        source_text = original_item.get("original", "")

        old_tokens = extract_placeholders(old_text)
        new_tokens = extract_placeholders(new_text)

        source_tokens = extract_placeholders(source_text)

        if old_tokens != new_tokens:
            continue

        if source_tokens and source_tokens != new_tokens:
            continue

        if not new_text.strip():
            continue

        corrected_map[item_id] = new_text

    output = []

    for item in items:
        copied = dict(item)
        item_id = str(item.get("id"))

        if item_id in corrected_map:
            copied["translated"] = corrected_map[item_id]

        output.append(copied)

    return output


def review_batch_json(api_key, batch_json):
    items = json.loads(batch_json)

    reviewed = review_batch(api_key, items)

    return json.dumps(
        reviewed,
        ensure_ascii=False
    )
