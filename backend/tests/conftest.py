import os
from pathlib import Path
import struct
import sys
from typing import Generator
import pytest

# Ensure backend directory is in sys.path
BACKEND_DIR = Path(__file__).resolve().parent.parent
if str(BACKEND_DIR) not in sys.path:
    sys.path.insert(0, str(BACKEND_DIR))

# Ensure demo environment variables are set before app instantiation
os.environ["APP_MODE"] = "demo"
os.environ["BHASHINI_API_KEY"] = ""
os.environ["BHASHINI_USER_ID"] = ""
os.environ["LLM_PROVIDER"] = "demo"
os.environ["LLM_API_KEY"] = ""
os.environ["GEMINI_API_KEY"] = ""
os.environ["LLM_MODEL"] = ""

from fastapi.testclient import TestClient
from app.api.live_routes import reset_live_state
from app.core.config import get_settings
from app.main import app


@pytest.fixture(autouse=True)
def setup_test_environment() -> Generator[None, None, None]:
    """Ensure settings are fresh and in demo mode for every test."""
    get_settings.cache_clear()
    reset_live_state()
    os.environ["APP_MODE"] = "demo"
    os.environ["BHASHINI_API_KEY"] = ""
    os.environ["BHASHINI_USER_ID"] = ""
    os.environ["LLM_PROVIDER"] = "demo"
    os.environ["LLM_API_KEY"] = ""
    os.environ["GEMINI_API_KEY"] = ""
    os.environ["LLM_MODEL"] = ""
    os.environ["LIVE_API_TOKEN"] = ""
    os.environ["LIVE_ALLOW_DEV_TEST_MODE"] = "false"
    os.environ["LIVE_RATE_LIMIT_PER_MINUTE"] = "60"
    yield
    reset_live_state()
    get_settings.cache_clear()


@pytest.fixture
def minimal_wav_bytes() -> bytes:
    """Generate a standard minimal 44-byte PCM WAV header."""
    riff_header = b"RIFF" + struct.pack("<I", 36) + b"WAVE"
    fmt_chunk = b"fmt " + struct.pack("<IHHIIHH", 16, 1, 1, 8000, 16000, 2, 16)
    data_chunk = b"data" + struct.pack("<I", 0)
    return riff_header + fmt_chunk + data_chunk


@pytest.fixture
def client() -> TestClient:
    """Provide a synchronous TestClient configured with FastAPI app."""
    return TestClient(app)
