from __future__ import annotations

import html
import json
import time
from collections import OrderedDict, deque

from fastapi import Depends, FastAPI, File, Form, Header, HTTPException, Request, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import HTMLResponse, JSONResponse

from .config import settings
from .planner import BasePlanner, PlannerUpstreamError, build_planner
from .schemas import (
    CommandResponse,
    DeleteAccountRequest,
    DeleteAccountResponse,
    DeviceContext,
    ReportRequest,
    ReportResponse,
    TextCommandRequest,
)
from .storage import ComplianceStore
from .tools import ALLOWED_TOOLS

app = FastAPI(
    title="Sawt AI — Google Play Compliant Backend Proxy",
    version="1.1.0",
    description="Backend proxy supporting Gemini native audio and Groq Whisper + LLM (no API keys stored in APK).",
)

if settings.cors_allowed_origins.strip():
    origins = [o.strip() for o in settings.cors_allowed_origins.split(",") if o.strip()]
    app.add_middleware(
        CORSMiddleware,
        allow_origins=origins,
        allow_methods=["GET", "POST"],
        allow_headers=["Authorization", "Content-Type"],
    )

# Bounded LRU rate-limit store to avoid unbounded memory growth under churn.
_rate_buckets: OrderedDict[str, deque[float]] = OrderedDict()
_store = ComplianceStore()
_planner: BasePlanner = build_planner()


@app.middleware("http")
async def add_security_headers(request: Request, call_next):
    response = await call_next(request)
    response.headers["X-Content-Type-Options"] = "nosniff"
    response.headers["X-Frame-Options"] = "DENY"
    response.headers["Referrer-Policy"] = "no-referrer"
    return response


@app.exception_handler(PlannerUpstreamError)
async def planner_error_handler(request: Request, exc: PlannerUpstreamError) -> JSONResponse:
    return JSONResponse(status_code=exc.status_code, content={"detail": exc.message_ar})


def get_store() -> ComplianceStore:
    return _store


def get_planner() -> BasePlanner:
    return _planner


async def verify_auth(authorization: str | None = Header(default=None)) -> None:
    """Dev bearer token check. Replace with Firebase Auth / JWT + Play Integrity in production."""
    if not settings.dev_auth_token:
        return
    expected = f"Bearer {settings.dev_auth_token}"
    if authorization != expected:
        raise HTTPException(status_code=401, detail="Unauthorized")


async def enforce_rate_limit(request: Request) -> None:
    client_ip = request.client.host if request.client else "unknown"
    now = time.monotonic()
    window = 60.0

    bucket = _rate_buckets.get(client_ip)
    if bucket is None:
        bucket = deque()
        _rate_buckets[client_ip] = bucket
    else:
        _rate_buckets.move_to_end(client_ip)

    while bucket and now - bucket[0] > window:
        bucket.popleft()

    while len(_rate_buckets) > settings.rate_limit_max_clients:
        _rate_buckets.popitem(last=False)

    if len(bucket) >= settings.rate_limit_per_minute:
        raise HTTPException(status_code=429, detail="Rate limit exceeded. Try again shortly.")
    bucket.append(now)


@app.get("/health")
async def health(planner: BasePlanner = Depends(get_planner)) -> dict[str, object]:
    return {
        "status": "ok",
        "version": app.version,
        "env": settings.app_env,
        "provider": planner.name,
        "tool_count": len(ALLOWED_TOOLS),
    }


@app.get("/v1/tools")
async def list_tools() -> dict[str, object]:
    return {
        "tools": [
            {
                "name": spec.name,
                "risk": spec.risk.value,
                "description": spec.description,
                "required": list(spec.required),
            }
            for spec in ALLOWED_TOOLS.values()
        ]
    }


@app.post(
    "/v1/command/text",
    response_model=CommandResponse,
    dependencies=[Depends(verify_auth), Depends(enforce_rate_limit)],
)
async def command_text(
    req: TextCommandRequest,
    planner: BasePlanner = Depends(get_planner),
) -> CommandResponse:
    return await planner.plan_text(req.text, req.device_context)


@app.post(
    "/v1/command/audio",
    response_model=CommandResponse,
    dependencies=[Depends(verify_auth), Depends(enforce_rate_limit)],
)
async def command_audio(
    audio: UploadFile = File(...),
    device_context: str = Form(default="{}"),
    planner: BasePlanner = Depends(get_planner),
) -> CommandResponse:
    allowed_mimes = {"audio/wav", "audio/x-wav", "audio/mp4", "audio/m4a", "audio/ogg", "audio/webm", "audio/aac"}
    mime = (audio.content_type or "audio/wav").split(";")[0].strip().lower()
    if mime not in allowed_mimes:
        raise HTTPException(status_code=415, detail=f"Unsupported audio type: {mime}")

    audio_bytes = await audio.read(settings.max_audio_bytes + 1)
    if len(audio_bytes) > settings.max_audio_bytes:
        raise HTTPException(status_code=413, detail="Audio clip too large.")
    if not audio_bytes:
        raise HTTPException(status_code=400, detail="Empty audio clip.")

    try:
        ctx = DeviceContext.model_validate(json.loads(device_context))
    except Exception:
        ctx = DeviceContext()

    return await planner.plan_audio(audio_bytes, mime, ctx)


@app.post(
    "/v1/reports",
    response_model=ReportResponse,
    dependencies=[Depends(verify_auth), Depends(enforce_rate_limit)],
)
async def submit_report(
    report: ReportRequest,
    store: ComplianceStore = Depends(get_store),
) -> ReportResponse:
    report_id = store.save_report(report)
    return ReportResponse(report_id=report_id, status="received")


@app.post(
    "/v1/account/delete",
    response_model=DeleteAccountResponse,
    dependencies=[Depends(verify_auth), Depends(enforce_rate_limit)],
)
async def delete_account(
    req: DeleteAccountRequest,
    store: ComplianceStore = Depends(get_store),
) -> DeleteAccountResponse:
    ticket_id = store.record_deletion(req.user_id, req.reason)
    return DeleteAccountResponse(ticket_id=ticket_id)


@app.get("/privacy", response_class=HTMLResponse)
async def privacy_policy() -> str:
    return """<!doctype html>
<html lang="ar" dir="rtl"><head><meta charset="utf-8"><title>سياسة الخصوصية - صوت AI</title></head>
<body style="font-family:sans-serif;max-width:720px;margin:2rem auto;line-height:1.8;padding:0 1rem">
<h1>سياسة الخصوصية - تطبيق صوت AI</h1>
<p><strong>بصمة الصوت:</strong> تُعالج وتُحفظ مشفّرة محلياً داخل جهازك فقط ولا تُرفع إلى الخوادم.</p>
<p><strong>الأوامر الصوتية:</strong> بعد موافقتك الصريحة، يُرسل المقطع الصوتي مؤقتاً عبر اتصال مشفّر (TLS) لمعالجته عبر مزود الذكاء الاصطناعي وتحويله إلى أوامر رسمية آمنة فقط، ولا يُباع أو يُستخدم للإعلانات.</p>
<p><strong>حذف البيانات:</strong> يمكنك حذف بصمة صوتك وسجلك من داخل التطبيق في أي وقت أو عبر <a href="/delete-account">صفحة حذف الحساب</a>.</p>
</body></html>"""


@app.get("/delete-account", response_class=HTMLResponse)
async def delete_account_page() -> str:
    return """<!doctype html>
<html lang="ar" dir="rtl"><head><meta charset="utf-8"><title>حذف الحساب والبيانات - صوت AI</title></head>
<body style="font-family:sans-serif;max-width:720px;margin:2rem auto;line-height:1.8;padding:0 1rem">
<h1>طلب حذف الحساب والبيانات</h1>
<p>يمكنك حذف جميع بياناتك مباشرة من التطبيق: <em>الإعدادات &larr; حذف الحساب وبصمة الصوت وكل البيانات</em>.</p>
<p>أو أرسل طلب حذف من هنا بدون إعادة تثبيت التطبيق:</p>
<form method="post" action="/delete-account" style="display:grid;gap:0.75rem;max-width:420px">
  <label>معرّف المستخدم (User ID)
    <input name="user_id" required maxlength="128" style="width:100%;padding:0.5rem" />
  </label>
  <label>السبب (اختياري)
    <input name="reason" maxlength="300" style="width:100%;padding:0.5rem" />
  </label>
  <button type="submit" style="padding:0.65rem;background:#dc2626;color:#fff;border:none;border-radius:6px;cursor:pointer">
    تأكيد حذف البيانات
  </button>
</form>
</body></html>"""


@app.post("/delete-account", response_class=HTMLResponse)
async def delete_account_form(
    user_id: str = Form(..., min_length=1, max_length=128),
    reason: str = Form(default="", max_length=300),
    store: ComplianceStore = Depends(get_store),
) -> str:
    ticket_id = store.record_deletion(user_id.strip(), reason.strip())
    safe_ticket = html.escape(ticket_id)
    return f"""<!doctype html>
<html lang="ar" dir="rtl"><head><meta charset="utf-8"><title>تم استلام طلب الحذف</title></head>
<body style="font-family:sans-serif;max-width:720px;margin:2rem auto;line-height:1.8;padding:0 1rem">
<h1>تم تسجيل طلب حذف البيانات بنجاح</h1>
<p>رقم التذكرة: <code>{safe_ticket}</code></p>
<p>تم حذف أي سجلات مرتبطة بالحساب من الخادم.</p>
</body></html>"""
