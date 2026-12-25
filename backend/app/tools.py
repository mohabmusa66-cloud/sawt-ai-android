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


# Allowlisted Play-Store-safe tools only (NO AccessibilityService autonomous actions).
ALLOWED_TOOLS: dict[str, ToolSpec] = {
    "system.set_alarm": ToolSpec(
        name="system.set_alarm",
        description="Set a device alarm using Android AlarmClock intent.",
        risk=RiskLevel.LOW,
        parameters={
            "hour": {"type": "INTEGER", "description": "Hour in 24-hour format (0-23)."},
            "minutes": {"type": "INTEGER", "description": "Minute (0-59)."},
            "label": {"type": "STRING", "description": "Short alarm label in Arabic or English."},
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
        description="Adjust media, ring, or alarm volume percentage.",
        risk=RiskLevel.LOW,
        parameters={
            "level_percent": {"type": "INTEGER", "description": "Volume level from 0 to 100."},
            "stream": {"type": "STRING", "description": "One of: media, ring, alarm."},
        },
        required=("level_percent",),
    ),
    "system.open_settings_panel": ToolSpec(
        name="system.open_settings_panel",
        description="Open an official Android Settings panel for user control.",
        risk=RiskLevel.LOW,
        parameters={
            "panel": {"type": "STRING", "description": "One of: wifi, internet, volume, bluetooth, nfc."},
        },
        required=("panel",),
    ),
    "app.open": ToolSpec(
        name="app.open",
        description="Launch a known installed app by friendly name (e.g., YouTube, WhatsApp, Camera, Maps, Calculator, Chrome).",
        risk=RiskLevel.LOW,
        parameters={
            "app_name": {"type": "STRING", "description": "Friendly app name to open."},
        },
        required=("app_name",),
    ),
    "web.search": ToolSpec(
        name="web.search",
        description="Search the web for a query using the default browser or search app.",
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
    "calendar.create_event": ToolSpec(
        name="calendar.create_event",
        description="Open calendar app pre-filled with a new event for user confirmation.",
        risk=RiskLevel.MEDIUM,
        parameters={
            "title": {"type": "STRING", "description": "Event title."},
            "date": {"type": "STRING", "description": "Date in YYYY-MM-DD format."},
            "hour": {"type": "INTEGER", "description": "Start hour in 24-hour format (0-23)."},
            "minutes": {"type": "INTEGER", "description": "Start minute (0-59)."},
            "duration_minutes": {"type": "INTEGER", "description": "Duration in minutes (default 60)."},
        },
        required=("title", "date", "hour"),
    ),
    "phone.dial": ToolSpec(
        name="phone.dial",
        description="Open the dialer pre-filled with a phone number (does not place call without user tap).",
        risk=RiskLevel.MEDIUM,
        parameters={
            "phone_number": {"type": "STRING", "description": "Phone number digits (optional leading +)."},
            "contact_name": {"type": "STRING", "description": "Optional display name."},
        },
        required=("phone_number",),
    ),
    "message.compose_whatsapp": ToolSpec(
        name="message.compose_whatsapp",
        description="Prepare a WhatsApp message draft via official wa.me link after biometric confirmation.",
        risk=RiskLevel.HIGH,
        parameters={
            "phone_number": {"type": "STRING", "description": "International digits phone number without spaces."},
            "text": {"type": "STRING", "description": "Message draft text."},
        },
        required=("text",),
    ),
    "email.compose": ToolSpec(
        name="email.compose",
        description="Prepare an email draft via ACTION_SENDTO mailto intent after biometric confirmation.",
        risk=RiskLevel.HIGH,
        parameters={
            "to": {"type": "STRING", "description": "Recipient email address."},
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
