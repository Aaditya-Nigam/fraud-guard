from fastapi.testclient import TestClient
import pytest
from app.services.llm_service import LLMService


def test_demo_process_end_to_end(
    client: TestClient, minimal_wav_bytes: bytes, monkeypatch: pytest.MonkeyPatch
) -> None:
    """Verify end-to-end audio processing pipeline from audio upload through analysis."""
    monkeypatch.setattr(LLMService, "_is_placeholder_prompt", lambda self, text: False)

    response = client.post(
        "/api/process",
        files={"file": ("incident.wav", minimal_wav_bytes, "audio/wav")},
    )
    assert response.status_code == 200
    data = response.json()

    # Stages checks
    assert "stages" in data
    assert data["stages"]["audio_received"] == "completed"
    assert data["stages"]["translation"] == "completed"
    assert data["stages"]["analysis"] == "completed"
    assert data["error"] is None

    # Translation result checks
    assert data["translation"] is not None
    assert data["translation"]["is_demo"] is True
    assert "OTP" in data["translation"]["translated_text"]

    # Analysis result checks
    assert data["analysis"] is not None
    assert data["analysis"]["risk_level"] == "HIGH"
    assert data["analysis"]["assessment"] == "POTENTIAL_FRAUD_INDICATORS"


def test_process_returns_all_stages(
    client: TestClient, minimal_wav_bytes: bytes
) -> None:
    """Verify that all pipeline stages are recorded even with placeholder prompt."""
    response = client.post(
        "/api/process",
        files={"file": ("incident.wav", minimal_wav_bytes, "audio/wav")},
    )
    assert response.status_code == 200
    data = response.json()
    stages = data.get("stages", {})
    assert "audio_received" in stages
    assert "translation" in stages
    assert "analysis" in stages
    assert stages["audio_received"] == "completed"
    assert stages["translation"] == "completed"
    assert stages["analysis"] == "completed"


def test_process_invalid_file_fails_early(client: TestClient) -> None:
    """Verify invalid file upload stops pipeline at audio_received stage."""
    response = client.post(
        "/api/process",
        files={"file": ("invalid.txt", b"plain text", "text/plain")},
    )
    assert response.status_code == 415
    data = response.json()
    assert data["stages"]["audio_received"] == "failed"
    assert "error" in data


def test_process_with_webm_codecs_mimetype(
    client: TestClient, minimal_wav_bytes: bytes
) -> None:
    """Verify that browser MediaRecorder MIME type (audio/webm;codecs=opus) is accepted."""
    response = client.post(
        "/api/process",
        files={"file": ("recording.webm", minimal_wav_bytes, "audio/webm;codecs=opus")},
    )
    assert response.status_code == 200
    data = response.json()
    assert data["stages"]["audio_received"] == "completed"
