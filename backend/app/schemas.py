from __future__ import annotations

from enum import Enum
from typing import Any

from pydantic import BaseModel, Field


class RiskLevel(str, Enum):
    LOW = "LOW"
    MEDIUM = "MEDIUM"
    HIGH = "HIGH"


class DeviceContext(BaseModel):
    locale: str = Field(default="ar-EG", max_length=20)
    timezone: str = Field(default="Africa/Cairo", max_length=64)
    local_iso_time: str | None = Field(default=None, max_length=64)
    installed_apps: list[str] = Field(default_factory=list, max_length=50)


class TextCommandRequest(BaseModel):
    text: str = Field(..., min_length=1, max_length=1000)
    device_context: DeviceContext = Field(default_factory=DeviceContext)


class AgentAction(BaseModel):
    tool: str
    params: dict[str, Any] = Field(default_factory=dict)
    risk: RiskLevel = RiskLevel.LOW
    summary_ar: str = ""


class SafetyFlags(BaseModel):
    needs_confirmation: bool = False
    risk_level: RiskLevel = RiskLevel.LOW
    blocked: bool = False
    block_reason: str | None = None


class CommandResponse(BaseModel):
    request_id: str
    provider: str
    transcript: str
    reply_ar: str
    safety_flags: SafetyFlags
    actions: list[AgentAction] = Field(default_factory=list)


class ReportRequest(BaseModel):
    request_id: str = Field(..., min_length=1, max_length=128)
    reason: str = Field(..., min_length=1, max_length=100)
    details: str = Field(default="", max_length=1000)
    reply_snippet: str = Field(default="", max_length=500)


class ReportResponse(BaseModel):
    report_id: str
    status: str = "received"


class DeleteAccountRequest(BaseModel):
    user_id: str = Field(..., min_length=1, max_length=128)
    reason: str = Field(default="", max_length=300)


class DeleteAccountResponse(BaseModel):
    ticket_id: str
    status: str = "deleted"
    message_ar: str = "تم حذف جميع البيانات المرتبطة بحسابك من الخادم."
