from fastapi.testclient import TestClient


def test_health_endpoint_returns_ok(client: TestClient) -> None:
    response = client.get("/api/health")
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "ok"
    assert "timestamp" in data


def test_health_shows_demo_mode(client: TestClient) -> None:
    response = client.get("/api/health")
    assert response.status_code == 200
    data = response.json()
    assert data["mode"] == "demo"


def test_config_status_endpoint(client: TestClient) -> None:
    response = client.get("/api/config/status")
    assert response.status_code == 200
    data = response.json()
    assert "app_mode" in data
    assert "bhashini_configured" in data
    assert "llm_configured" in data
    assert "llm_provider" in data
    assert "prompt_configured" in data
    assert "source_language" in data
    assert "target_language" in data

    # Verify no secret credentials leaked
    assert "api_key" not in data
    assert "ulcaApiKey" not in data
    assert "LLM_API_KEY" not in data


def test_config_status_shows_bhashini_not_configured(client: TestClient) -> None:
    response = client.get("/api/config/status")
    assert response.status_code == 200
    data = response.json()
    assert data["bhashini_configured"] is False


def test_config_status_shows_llm_not_configured(client: TestClient) -> None:
    response = client.get("/api/config/status")
    assert response.status_code == 200
    data = response.json()
    assert data["llm_configured"] is False
    assert data["llm_provider"] == "demo"
