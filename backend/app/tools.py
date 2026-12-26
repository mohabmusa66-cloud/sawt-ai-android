from __future__ import annotations

from dataclasses import dataclass
from typing import Any

from .schemas import RiskLevel


@dataclass(frozen=True)
class ToolSpec:
    name: str
    description: str
    risk: RiskLevel
    parameters: dict[str, Any]
    required: tuple[str, ...] = ()


# Allowlisted 20 Play-Store-safe tools (NO AccessibilityService autonomous actions).
ALLOWED_TOOLS: dict[str, ToolSpec] = {
    "system.set_alarm": ToolSpec(
        name="system.set_alarm",
        description="Set a device alarm using Android AlarmClock intent.",
        risk=RiskLevel.LOW,
        parameters={
            "hour": {"type": "INTEGER", "description": "Hour in 24-hour format (0-23)."},
            "minutes": {"type": "INTEGER", "description": "Minute (0-59)."},
            "label": {"type": "STRING", "description": "Short alarm label."},
        },
        required=("hour", "minutes"),
    ),
    "system.set_timer": ToolSpec(
        name="system.set_timer",
        description="Start a countdown timer on the device.",
        risk=RiskLevel.LOW,
        parameters={
            "seconds": {"type": "INTEGER", "description": "Duration in seconds (1-86400)."},
            "label": {"type": "STRING", "description": "Optional timer label."},
        },
        required=("seconds",),
    ),
    "system.toggle_flashlight": ToolSpec(
        name="system.toggle_flashlight",
        description="Turn the phone flashlight on or off.",
        risk=RiskLevel.LOW,
        parameters={
            "enabled": {"type": "BOOLEAN", "description": "true to turn on, false to turn off."},
        },
        required=("enabled",),
    ),
    "system.set_volume": ToolSpec(
        name="system.set_volume",
        description="Adjust media, ring, or alarm volume (percentage or mode up/down).",
        risk=RiskLevel.LOW,
        parameters={
            "level_percent": {"type": "INTEGER", "description": "Volume level from 0 to 100."},
            "stream": {"type": "STRING", "description": "One of: media, ring, alarm."},
            "mode": {"type": "STRING", "description": "Optional: up or down."},
        },
    ),
    "system.set_ringer_mode": ToolSpec(
        name="system.set_ringer_mode",
        description="Set phone ringer mode to silent, vibrate, or normal.",
        risk=RiskLevel.LOW,
        parameters={
            "mode": {"type": "STRING", "description": "One of: silent, vibrate, normal."},
        },
        required=("mode",),
    ),
    "system.get_battery": ToolSpec(
        name="system.get_battery",
        description="Read current phone battery percentage and charging status.",
        risk=RiskLevel.LOW,
        parameters={},
    ),
    "system.get_time": ToolSpec(
        name="system.get_time",
        description="Read current local time and date in Egyptian Arabic.",
        risk=RiskLevel.LOW,
        parameters={},
    ),
    "system.open_settings_panel": ToolSpec(
        name="system.open_settings_panel",
        description="Open an official Android Settings panel.",
        risk=RiskLevel.LOW,
        parameters={
            "panel": {"type": "STRING", "description": "wifi, internet, volume, bluetooth, nfc, location, display, airplane, battery."},
        },
        required=("panel",),
    ),
    "tts.speak_text": ToolSpec(
        name="tts.speak_text",
        description="Read any exact sentence or text aloud verbatim using device TTS.",
        risk=RiskLevel.LOW,
        parameters={
            "text": {"type": "STRING", "description": "Exact text to read aloud."},
        },
        required=("text",),
    ),
    "app.open": ToolSpec(
        name="app.open",
        description="Launch an installed app by Arabic or English name (YouTube, WhatsApp, Telegram, Facebook, Instagram, Maps, etc.).",
        risk=RiskLevel.LOW,
        parameters={
            "app_name": {"type": "STRING", "description": "Friendly app name to open."},
        },
        required=("app_name",),
    ),
    "camera.open": ToolSpec(
        name="camera.open",
        description="Open camera in photo, selfie, or video mode.",
        risk=RiskLevel.LOW,
        parameters={
            "mode": {"type": "STRING", "description": "One of: photo, selfie, video."},
        },
    ),
    "youtube.search": ToolSpec(
        name="youtube.search",
        description="Search or play something directly on YouTube.",
        risk=RiskLevel.LOW,
        parameters={
            "query": {"type": "STRING", "description": "Video or song search query."},
        },
        required=("query",),
    ),
    "web.search": ToolSpec(
        name="web.search",
        description="Search the web for a query.",
        risk=RiskLevel.LOW,
        parameters={
            "query": {"type": "STRING", "description": "Search query text."},
        },
        required=("query",),
    ),
    "maps.navigate": ToolSpec(
        name="maps.navigate",
        description="Open maps navigation toward a place or address.",
        risk=RiskLevel.LOW,
        parameters={
            "destination": {"type": "STRING", "description": "Destination place or address."},
        },
        required=("destination",),
    ),
    "share.text": ToolSpec(
        name="share.text",
        description="Open Android share sheet with text.",
        risk=RiskLevel.LOW,
        parameters={
            "text": {"type": "STRING", "description": "Text to share."},
        },
        required=("text",),
    ),
    "calendar.create_event": ToolSpec(
        name="calendar.create_event",
        description="Open calendar app pre-filled with a new event.",
        risk=RiskLevel.MEDIUM,
        parameters={
            "title": {"type": "STRING", "description": "Event title."},
            "date": {"type": "STRING", "description": "Date in YYYY-MM-DD format."},
            "hour": {"type": "INTEGER", "description": "Start hour (0-23)."},
            "minutes": {"type": "INTEGER", "description": "Start minute (0-59)."},
            "duration_minutes": {"type": "INTEGER", "description": "Duration in minutes (default 60)."},
        },
        required=("title", "date", "hour"),
    ),
    "phone.dial": ToolSpec(
        name="phone.dial",
        description="Open dialer pre-filled with a number or resolved contact name.",
        risk=RiskLevel.MEDIUM,
        parameters={
            "phone_number": {"type": "STRING", "description": "Phone number digits."},
            "contact_name": {"type": "STRING", "description": "Contact name to look up on device."},
        },
    ),
    "phone.call": ToolSpec(
        name="phone.call",
        description="Place a phone call directly (when CALL_PHONE is granted) by phone_number or contact_name.",
        risk=RiskLevel.MEDIUM,
        parameters={
            "phone_number": {"type": "STRING", "description": "Phone number digits if spoken."},
            "contact_name": {"type": "STRING", "description": "Contact name to look up on device."},
        },
    ),
    "message.compose_sms": ToolSpec(
        name="message.compose_sms",
        description="Prepare an SMS draft by phone_number or contact_name.",
        risk=RiskLevel.MEDIUM,
        parameters={
            "phone_number": {"type": "STRING", "description": "Phone number digits if known."},
            "contact_name": {"type": "STRING", "description": "Contact name to resolve."},
            "text": {"type": "STRING", "description": "SMS body text."},
        },
        required=("text",),
    ),
    "message.compose_whatsapp": ToolSpec(
        name="message.compose_whatsapp",
        description="Open WhatsApp directly to a contact or Egyptian phone number with message pre-filled.",
        risk=RiskLevel.HIGH,
        parameters={
            "phone_number": {"type": "STRING", "description": "Phone number if spoken."},
            "contact_name": {"type": "STRING", "description": "Contact name to resolve on device."},
            "text": {"type": "STRING", "description": "Message text."},
        },
        required=("text",),
    ),
    "email.compose": ToolSpec(
        name="email.compose",
        description="Prepare an email draft via mailto intent.",
        risk=RiskLevel.HIGH,
        parameters={
            "to": {"type": "STRING", "description": "Recipient email address."},
            "contact_name": {"type": "STRING", "description": "Optional contact name to resolve email."},
            "subject": {"type": "STRING", "description": "Email subject."},
            "body": {"type": "STRING", "description": "Email body draft."},
        },
        required=("subject", "body"),
    ),
}


def gemini_function_declarations() -> list[dict[str, Any]]:
    declarations: list[dict[str, Any]] = []
    for spec in ALLOWED_TOOLS.values():
        declarations.append(
            {
                "name": spec.name.replace(".", "__"),
                "description": spec.description,
                "parameters": {
                    "type": "OBJECT",
                    "properties": spec.parameters,
                    "required": list(spec.required),
                },
            }
        )
    return declarations
