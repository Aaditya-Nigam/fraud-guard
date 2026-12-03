import io
from fastapi.testclient import TestClient
import pytest
from app.core.config import get_settings


def test_demo_mode_translation(client: TestClient, minimal_wav_bytes: bytes) -> None:
    response = client.post(
        "/api/audio/translate",
        files={"file": ("test.wav", minimal_wav_bytes, "audio/wav")},
    )
    assert response.status_code == 200
    data = response.json()
    assert data["is_demo"] is True
    assert "OTP" in data["translated_text"]
    assert "बैंक" in data["source_text"] or len(data["source_text"]) > 0


def test_upload_invalid_file_type(client: TestClient) -> None:
    response = client.post(
        "/api/audio/translate",
        files={"file": ("sample.txt", b"plain text content", "text/plain")},
    )
    assert response.status_code == 415
    data = response.json()
    assert "detail" in data


def test_upload_oversized_file(
    client: TestClient, minimal_wav_bytes: bytes, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("MAX_AUDIO_SIZE_MB", "0")
    get_settings.cache_clear()

    response = client.post(
        "/api/audio/translate",
        files={"file": ("test.wav", minimal_wav_bytes, "audio/wav")},
    )
    assert response.status_code == 413
    data = response.json()
    assert "detail" in data


def test_upload_empty_file(client: TestClient) -> None:
    response = client.post(
        "/api/audio/translate",
        files={"file": ("empty.wav", b"", "audio/wav")},
    )
    assert response.status_code == 400
    data = response.json()
    assert "detail" in data


def test_translation_returns_expected_fields(
    client: TestClient, minimal_wav_bytes: bytes
) -> None:
    response = client.post(
        "/api/audio/translate",
        files={"file": ("test.wav", minimal_wav_bytes, "audio/wav")},
    )
    assert response.status_code == 200
    data = response.json()
    assert "source_text" in data
    assert "translated_text" in data
    assert "is_demo" in data
    assert "confidence" in data


def test_gemini_audio_mime_mapping() -> None:
    from app.services.bhashini_service import BhashiniService
    from app.core.config import Settings

    svc = BhashiniService(Settings())
    assert svc._gemini_mime_type("audio/webm;codecs=opus") == "audio/webm"
    assert svc._gemini_mime_type("audio/wav") == "audio/wav"
    assert svc._gemini_mime_type("audio/mpeg") == "audio/mp3"
