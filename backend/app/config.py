from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    app_env: str = "development"
    planner_provider: str = "auto"  # "auto" | "gemini" | "groq" | "local"

    gemini_api_key: str = ""
    gemini_model: str = "gemini-2.5-flash"

    groq_api_key: str = ""
    groq_stt_model: str = "whisper-large-v3-turbo"
    groq_llm_model: str = "llama-3.3-70b-versatile"

    dev_auth_token: str = ""
    rate_limit_per_minute: int = 30
    rate_limit_max_clients: int = 5000
    max_audio_bytes: int = 5 * 1024 * 1024
    db_path: str = "./data/sawt_backend.db"
    public_delete_url: str = "https://example.com/delete-account"
    cors_allowed_origins: str = ""


settings = Settings()
