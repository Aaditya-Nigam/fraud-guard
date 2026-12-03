from functools import lru_cache
from pathlib import Path
from typing import List
from pydantic_settings import BaseSettings, SettingsConfigDict

BACKEND_DIR = Path(__file__).resolve().parent.parent.parent
PROJECT_ROOT = BACKEND_DIR.parent
DEFAULT_PROMPT_PATH = BACKEND_DIR / "prompts" / "fraud_analysis_prompt.txt"
DEFAULT_LIVE_PROMPT_PATH = BACKEND_DIR / "prompts" / "live_fraud_prompt.txt"


class Settings(BaseSettings):
    APP_MODE: str = "demo"
    BHASHINI_API_KEY: str = ""
    BHASHINI_USER_ID: str = ""
    BHASHINI_PIPELINE_ID: str = "64392f96daac500b55c543cd"
    BHASHINI_SOURCE_LANGUAGE: str = "hi"
    BHASHINI_TARGET_LANGUAGE: str = "en"
    BHASHINI_API_BASE_URL: str = (
        "https://meity-auth.ulcacontrib.org/ulca/apis/v0/model/getModelsPipeline"
    )
    GEMINI_API_KEY: str = ""
    LLM_PROVIDER: str = "gemini"
    LLM_API_KEY: str = ""
    LLM_MODEL: str = "gemini-3.5-flash"
    LLM_API_BASE_URL: str = ""
    MAX_AUDIO_SIZE_MB: int = 20
    REQUEST_TIMEOUT_SECONDS: int = 60
    ALLOWED_AUDIO_TYPES: List[str] = [
        "audio/wav",
        "audio/mpeg",
        "audio/mp3",
        "audio/webm",
        "audio/ogg",
        "audio/opus",
        "audio/x-wav",
        "audio/wave",
        "audio/mp4",
        "audio/m4a",
        "audio/x-m4a",
        "audio/aac",
        "audio/flac",
        "audio/x-flac",
        "audio/amr",
        "audio/amr-wb",
        "audio/3gpp",
        "video/webm",
        "video/mp4",
    ]
    ALLOWED_AUDIO_EXTENSIONS: List[str] = [
        ".wav",
        ".mp3",
        ".webm",
        ".ogg",
        ".opus",
        ".m4a",
        ".mp4",
        ".aac",
        ".flac",
        ".amr",
        ".3gp",
    ]
    PROMPT_PATH: Path = DEFAULT_PROMPT_PATH
    LIVE_PROMPT_PATH: Path = DEFAULT_LIVE_PROMPT_PATH

    # Live call monitoring security, retention, and limits
    LIVE_API_TOKEN: str = ""
    LIVE_SESSION_TTL_SECONDS: int = 3600
    LIVE_RATE_LIMIT_PER_MINUTE: int = 60
    LIVE_MAX_SNAPSHOT_MB: int = 20
    LIVE_MAX_SNAPSHOT_DURATION_SECONDS: int = 3600
    LIVE_ALLOW_DEV_TEST_MODE: bool = False
    CORS_ALLOW_ORIGINS: List[str] = ["http://localhost:5173", "http://localhost:3000"]

    model_config = SettingsConfigDict(
        env_file=(
            str(PROJECT_ROOT / ".env"),
            str(BACKEND_DIR / ".env"),
            ".env",
        ),
        env_file_encoding="utf-8",
        extra="ignore",
    )

    @property
    def is_demo_mode(self) -> bool:
        return self.APP_MODE.strip().lower() == "demo"

    @property
    def bhashini_configured(self) -> bool:
        return bool(self.BHASHINI_API_KEY.strip() and self.BHASHINI_USER_ID.strip())

    @property
    def llm_configured(self) -> bool:
        provider = self.LLM_PROVIDER.strip().lower()
        if provider == "demo":
            return False
        api_key = self.GEMINI_API_KEY.strip() or self.LLM_API_KEY.strip()
        model = self.LLM_MODEL.strip() or ("gemini-3.5-flash" if provider in ("gemini", "google") else "")
        return bool(api_key and model)

    def _is_prompt_file_configured(self, path: Path) -> bool:
        prompt_file = Path(path)
        if not prompt_file.exists() or not prompt_file.is_file():
            return False
        try:
            content = prompt_file.read_text(encoding="utf-8").strip()
            if not content:
                return False
            lower_content = content.lower()
            if "placeholder" in lower_content or "not yet been configured" in lower_content:
                return False
            return True
        except Exception:
            return False

    @property
    def prompt_configured(self) -> bool:
        return self._is_prompt_file_configured(self.PROMPT_PATH)

    @property
    def live_prompt_configured(self) -> bool:
        return self._is_prompt_file_configured(self.LIVE_PROMPT_PATH)


@lru_cache
def get_settings() -> Settings:
    return Settings()
