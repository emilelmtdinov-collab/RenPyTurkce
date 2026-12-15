
import json
import re
import time
import socket
import urllib.request
import urllib.error


MODEL = "gemini-3.8-flash"

API_URL = (
    "https://generativelanguage.googleapis.com/v1beta/models/"
    + MODEL
    + ":generateContent"
)

TIMEOUT = 120
MAX_RETRIES = 3


def extract_json(text):
    text = text.strip()

    text = re.sub(r"^```json\s*", "", text)
    text = re.sub(r"^```\s*", "", text)
    text = re.sub(r"\s*```$", "", text)

    try:
        return json.loads(text)
    except Exception:
        start = text.find("{")
        end = text.rfind("}")

        if start < 0 or end <= start:
            raise ValueError("Gemini düzgün JSON qaytarmadı.")

        return json.loads(text[start:end + 1])


def translate_batch(api_key, batch):

    if not api_key:
        raise ValueError("Gemini API açarı daxil edilməyib.")

    if not batch:
        return {"translations": []}

    prompt_data = []

    for item in batch:
        prompt_data.append({
            "id": item.get("id"),
            "speaker": item.get("speaker", ""),
            "type": item.get("type", "dialogue"),
            "context_before": item.get("context_before", ""),
            "text": item.get("original", ""),
            "context_after": item.get("context_after", "")
        })

    prompt = """
You are a professional English-to-Turkish visual novel translator.

Translate every text into natural, fluent Turkish.

IMPORTANT RULES:

1. Preserve the exact meaning of every sentence.
2. Use natural Turkish, not literal machine translation.
3. Consider the speaker and surrounding context.
4. Preserve character names, locations and fictional names.
5. Never translate Ren'Py code.
6. Preserve every placeholder exactly:
   [player], [player_name], {i}, {b}, {/i}, {/b},
   %(name)s, %s, %d, %% and similar tokens.
7. Preserve punctuation and meaningful line breaks.
8. Do not combine separate IDs.
9. Do not omit any ID.
10. Return every ID exactly once.
11. Do not add explanations or comments.
12. Translate dialogue naturally according to the speaker.
13. Translate narration as fluent literary Turkish.
14. Short expressions must remain short.
15. Do not invent information that is not in the source.

Return ONLY valid JSON.

Required format:

{
  "translations": [
    {
      "id": 1,
      "translated": "Türkçe çeviri"
    }
  ]
}

Texts:
""" + json.dumps(prompt_data, ensure_ascii=False)

    payload = {
        "contents": [{
            "parts": [{
                "text": prompt
            }]
        }],
        "generationConfig": {
            "temperature": 0.2,
            "maxOutputTokens": 4096,
            "responseMimeType": "application/json"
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
                    + json.dumps(result, ensure_ascii=False)[:1000]
                )

            parts = candidates[0].get(
                "content", {}
            ).get("parts", [])

            response_text = "".join(
                part.get("text", "")
                for part in parts
            )

            if not response_text.strip():
                raise Exception("Gemini boş cavab qaytardı.")

            parsed = extract_json(response_text)

            translations = parsed.get("translations")

            if not isinstance(translations, list):
                raise Exception("JSON translations siyahısı tapılmadı.")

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

                time.sleep(min(3 * (2 ** attempt), 20))
                continue

            raise Exception(
                "Gemini HTTP "
                + str(e.code)
                + ": "
                + error_body[:1200]
            )

        except (
            TimeoutError,
            socket.timeout,
            urllib.error.URLError
        ) as e:

            if attempt < MAX_RETRIES - 1:
                time.sleep(min(3 * (2 ** attempt), 20))
                continue

            raise Exception("Bağlantı xətası: " + str(e))

    raise Exception("Gemini tərcüməsi uğursuz oldu.")


def translate_batch_json(api_key, batch_json):

    batch = json.loads(batch_json)

    result = translate_batch(
        api_key,
        batch
    )

    return json.dumps(
        result,
        ensure_ascii=False
    )
