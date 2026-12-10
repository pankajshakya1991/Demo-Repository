from __future__ import annotations

import os
from contextlib import asynccontextmanager
from typing import Any

import httpx
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

from storage import ConversationStore

OLLAMA_URL = os.getenv("JAADU_OLLAMA_URL", "http://127.0.0.1:11434").rstrip("/")
OLLAMA_MODEL = os.getenv("JAADU_MODEL", "qwen2.5:3b")
OLLAMA_TIMEOUT = float(os.getenv("JAADU_OLLAMA_TIMEOUT", "180"))
DATA_DIR = os.getenv(
    "JAADU_DATA_DIR",
    os.path.join(os.getenv("APPDATA", os.path.expanduser("~")), "JAADU"),
)
STORE = ConversationStore(DATA_DIR)


class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=12000)
    conversation_id: str | None = Field(default=None, max_length=80)
    language: str = Field(default="auto", pattern="^(auto|hi|en)$")


class ChatResponse(BaseModel):
    conversation_id: str
    reply: str
    model: str
    provider: str = "ollama-local"


@asynccontextmanager
async def lifespan(app: FastAPI):
    STORE.initialize()
    yield


app = FastAPI(
    title="JAADU PC Brain",
    version="0.5.0",
    description="Local-first personal AI backend. The Ollama model runs on this PC.",
    lifespan=lifespan,
)


@app.get("/api/health")
async def health() -> dict[str, Any]:
    ollama_ok = False
    installed_models: list[str] = []
    try:
        async with httpx.AsyncClient(timeout=5) as client:
            response = await client.get(f"{OLLAMA_URL}/api/tags")
            response.raise_for_status()
            payload = response.json()
            installed_models = [
                item.get("name", "") for item in payload.get("models", [])
                if item.get("name")
            ]
            ollama_ok = True
    except (httpx.HTTPError, ValueError):
        pass
    return {
        "service": "jaadu-pc-brain",
        "version": "0.5.0",
        "status": "online",
        "ollama_connected": ollama_ok,
        "configured_model": OLLAMA_MODEL,
        "installed_models": installed_models,
    }


@app.get("/api/models")
async def models() -> dict[str, Any]:
    try:
        async with httpx.AsyncClient(timeout=10) as client:
            response = await client.get(f"{OLLAMA_URL}/api/tags")
            response.raise_for_status()
            return response.json()
    except httpx.HTTPError as exc:
        raise HTTPException(
            status_code=503,
            detail="Ollama is not reachable. Start Ollama on this PC first.",
        ) from exc


@app.get("/api/conversations/{conversation_id}")
async def conversation(conversation_id: str) -> dict[str, Any]:
    return {"conversation_id": conversation_id, "messages": STORE.get_messages(conversation_id)}


@app.post("/api/chat", response_model=ChatResponse)
async def chat(request: ChatRequest) -> ChatResponse:
    conversation_id = request.conversation_id or STORE.new_conversation_id()
    history = STORE.get_messages(conversation_id, limit=16)

    language_rule = {
        "hi": "Reply in natural Hindi.",
        "en": "Reply in English.",
        "auto": "Reply in the same language as the user's latest message (Hindi or English).",
    }[request.language]
    system_prompt = (
        "You are JAADU, a helpful personal AI assistant. "
        "Think carefully, explain uncertainty honestly, and do not pretend to have used tools "
        "or accessed information that you have not. " + language_rule
    )

    messages = [{"role": "system", "content": system_prompt}]
    messages.extend(
        {"role": item["role"], "content": item["content"]}
        for item in history
        if item["role"] in {"user", "assistant"}
    )
    messages.append({"role": "user", "content": request.message})

    try:
        async with httpx.AsyncClient(timeout=OLLAMA_TIMEOUT) as client:
            response = await client.post(
                f"{OLLAMA_URL}/api/chat",
                json={
                    "model": OLLAMA_MODEL,
                    "messages": messages,
                    "stream": False,
                    "options": {"temperature": 0.7},
                },
            )
            response.raise_for_status()
            payload = response.json()
            reply = payload.get("message", {}).get("content", "").strip()
            if not reply:
                raise ValueError("The local model returned an empty response.")
    except httpx.ConnectError as exc:
        raise HTTPException(
            status_code=503,
            detail="Local AI is not running. Install/start Ollama and download the configured model.",
        ) from exc
    except httpx.TimeoutException as exc:
        raise HTTPException(status_code=504, detail="The local AI took too long to respond.") from exc
    except (httpx.HTTPError, ValueError) as exc:
        raise HTTPException(status_code=502, detail=f"Local AI request failed: {exc}") from exc

    STORE.add_message(conversation_id, "user", request.message)
    STORE.add_message(conversation_id, "assistant", reply)
    return ChatResponse(
        conversation_id=conversation_id,
        reply=reply,
        model=payload.get("model", OLLAMA_MODEL),
    )
