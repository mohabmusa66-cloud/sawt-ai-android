from __future__ import annotations

import re
from typing import Any

from .schemas import AgentAction, RiskLevel, SafetyFlags
from .tools import ALLOWED_TOOLS

RISK_ORDER = {
    RiskLevel.LOW: 0,
    RiskLevel.MEDIUM: 1,
    RiskLevel.HIGH: 2,
}

# Normalize Arabic-Indic (٠-٩) and Persian/Eastern Arabic-Indic (۰-۹) digits to ASCII 0-9.
_DIGIT_TRANSLATION = str.maketrans("٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹", "01234567890123456789")

# Basic content safeguard patterns required by Play AI-Generated Content policy.
# Production deployments should pair this with provider moderation APIs & automated red-teaming.
BLOCKED_PATTERNS = [
    re.compile(r"\b(how to make a bomb|kill yourself|suicide method)\b", re.IGNORECASE),
    re.compile(r"(طريقة صنع قنبلة|ازاي انتحر|كيف أنتحر)", re.IGNORECASE),
]

# Prompt-injection guard: strip common delimiter spoofing phrases from untrusted user transcripts.
_INJECTION_CONTROL = re.compile(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]")


def normalize_digits(text: str) -> str:
    return text.translate(_DIGIT_TRANSLATION)


def sanitize_user_text(text: str) -> str:
    cleaned = _INJECTION_CONTROL.sub(" ", text).strip()
    return normalize_digits(cleaned)


def check_input_safety(text: str) -> tuple[bool, str | None]:
    normalized = sanitize_user_text(text)
    for pat in BLOCKED_PATTERNS:
        if pat.search(normalized):
            return False, "عذراً، لا أستطيع المساعدة في هذا الطلب لاعتبارات السلامة."
    return True, None


def sanitize_and_score_actions(raw_actions: list[AgentAction]) -> tuple[list[AgentAction], SafetyFlags]:
    """Enforce server-side allowlist and authoritative risk levels regardless of LLM output."""
    safe_actions: list[AgentAction] = []
    max_risk = RiskLevel.LOW

    for action in raw_actions:
        spec = ALLOWED_TOOLS.get(action.tool)
        if spec is None:
            continue

        cleaned_params = _validate_params(action.tool, action.params)
        if cleaned_params is None:
            continue

        # Never downgrade risk below the tool's authoritative policy level.
        authoritative_risk = spec.risk
        if RISK_ORDER[action.risk] > RISK_ORDER[authoritative_risk]:
            authoritative_risk = action.risk

        if RISK_ORDER[authoritative_risk] > RISK_ORDER[max_risk]:
            max_risk = authoritative_risk

        safe_actions.append(
            AgentAction(
                tool=spec.name,
                params=cleaned_params,
                risk=authoritative_risk,
                summary_ar=action.summary_ar.strip()[:160],
            )
        )

    flags = SafetyFlags(
        needs_confirmation=max_risk in (RiskLevel.MEDIUM, RiskLevel.HIGH),
        risk_level=max_risk,
        blocked=False,
    )
    return safe_actions, flags


def _to_int(value: Any) -> int | None:
    try:
        if isinstance(value, bool):
            return None
        return int(float(normalize_digits(str(value).strip())))
    except (ValueError, TypeError):
        return None


def _validate_params(tool_name: str, params: dict) -> dict | None:
    if not isinstance(params, dict):
        return None

    spec = ALLOWED_TOOLS[tool_name]
    for req in spec.required:
        if req not in params or params[req] is None:
            return None

    cleaned = dict(params)
    if tool_name == "system.set_alarm":
        hour = _to_int(cleaned["hour"])
        minutes = _to_int(cleaned["minutes"])
        if hour is None or minutes is None or not (0 <= hour <= 23 and 0 <= minutes <= 59):
            return None
        cleaned["hour"] = hour
        cleaned["minutes"] = minutes
        cleaned["label"] = str(cleaned.get("label", "منبه")).strip()[:60] or "منبه"

    elif tool_name == "system.set_timer":
        seconds = _to_int(cleaned["seconds"])
        if seconds is None or not (1 <= seconds <= 86400):
            return None
        cleaned["seconds"] = seconds
        cleaned["label"] = str(cleaned.get("label", "مؤقت")).strip()[:60] or "مؤقت"

    elif tool_name == "system.set_volume":
        mode = str(cleaned.get("mode", "")).lower().strip()
        stream = str(cleaned.get("stream", "media")).lower()
        if stream not in {"media", "ring", "alarm"}:
            stream = "media"
        cleaned["stream"] = stream
        if mode in {"up", "down"}:
            cleaned["mode"] = mode
        else:
            raw_level = _to_int(cleaned.get("level_percent"))
            if raw_level is None:
                return None
            cleaned["level_percent"] = max(0, min(100, raw_level))

    elif tool_name == "system.set_ringer_mode":
        mode = str(cleaned.get("mode", "normal")).lower().strip()
        if mode not in {"silent", "mute", "vibrate", "normal"}:
            return None
        cleaned["mode"] = mode

    elif tool_name == "system.toggle_flashlight":
        val = cleaned["enabled"]
        if isinstance(val, str):
            cleaned["enabled"] = val.strip().lower() in {"true", "1", "yes", "on"}
        else:
            cleaned["enabled"] = bool(val)

    elif tool_name == "system.open_settings_panel":
        panel = str(cleaned["panel"]).lower().strip()
        allowed_panels = {"wifi", "internet", "data", "volume", "sound", "bluetooth", "nfc", "location", "display", "airplane", "battery"}
        if panel not in allowed_panels:
            return None
        cleaned["panel"] = panel

    elif tool_name == "app.open":
        name = str(cleaned["app_name"]).strip()[:60]
        if not name:
            return None
        cleaned["app_name"] = name

    elif tool_name == "web.search" or tool_name == "youtube.search":
        q = str(cleaned["query"]).strip()[:200]
        if not q:
            return None
        cleaned["query"] = q

    elif tool_name == "maps.navigate":
        dest = str(cleaned["destination"]).strip()[:200]
        if not dest:
            return None
        cleaned["destination"] = dest

    elif tool_name in {"phone.dial", "phone.call"}:
        contact_name = str(cleaned.get("contact_name", "")).strip()[:60]
        raw_num = normalize_digits(str(cleaned.get("phone_number", "")))
        digits = re.sub(r"[^0-9+]", "", raw_num)
        if "+" in digits[1:]:
            digits = digits[0] + digits[1:].replace("+", "")
        if not contact_name and (len(digits) < 3 or len(digits) > 20):
            return None
        cleaned["phone_number"] = digits
        cleaned["contact_name"] = contact_name

    elif tool_name == "message.compose_whatsapp":
        if "phone_number" in cleaned and cleaned["phone_number"] is not None:
            raw_num = normalize_digits(str(cleaned["phone_number"]))
            cleaned["phone_number"] = re.sub(r"[^0-9]", "", raw_num)[:20]
        msg = str(cleaned["text"]).strip()[:1000]
        if not msg:
            return None
        cleaned["text"] = msg

    elif tool_name == "email.compose":
        to_addr = str(cleaned.get("to", "")).strip()[:160]
        if to_addr and not re.match(r"^[^@\s]+@[^@\s]+\.[^@\s]+$", to_addr):
            to_addr = ""
        cleaned["to"] = to_addr
        cleaned["subject"] = str(cleaned["subject"]).strip()[:160]
        cleaned["body"] = str(cleaned["body"]).strip()[:2000]

    elif tool_name == "calendar.create_event":
        hour = _to_int(cleaned["hour"])
        minutes = _to_int(cleaned.get("minutes", 0))
        duration = _to_int(cleaned.get("duration_minutes", 60))
        date_str = normalize_digits(str(cleaned["date"]).strip())
        if hour is None or minutes is None or duration is None:
            return None
        if not (0 <= hour <= 23 and 0 <= minutes <= 59):
            return None
        if not re.match(r"^\d{4}-\d{2}-\d{2}$", date_str):
            return None
        cleaned["date"] = date_str
        cleaned["hour"] = hour
        cleaned["minutes"] = minutes
        cleaned["duration_minutes"] = max(15, min(720, duration))
        cleaned["title"] = str(cleaned["title"]).strip()[:100] or "موعد"

    return cleaned
