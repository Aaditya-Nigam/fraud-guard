from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from app.api.live_routes import live_router
from app.api.routes import router
from app.core.config import get_settings


def create_app() -> FastAPI:
    settings = get_settings()
    app = FastAPI(
        title="Haryanvi Fraud Risk Analyzer API",
        description="API for translating Haryanvi speech and analyzing for fraud indicators",
        version="1.1.0",
    )
    app.add_middleware(
        CORSMiddleware,
        allow_origins=settings.CORS_ALLOW_ORIGINS,
        allow_credentials=True,
        allow_methods=["*"],
        allow_headers=["*"],
    )
    app.include_router(router)
    app.include_router(live_router)
    return app


app = create_app()
