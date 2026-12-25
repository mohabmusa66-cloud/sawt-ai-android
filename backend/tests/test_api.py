import os
import tempfile
from unittest.mock import AsyncMock, patch

import httpx
import pytest
from fastapi.testclient import TestClient

from app.main import app, get_store
from app.planner import GroqWhisperPlanner, PlannerUpstreamError
from app.safety import normalize_digits, sanitize_and_score_actions
from app.schemas import AgentAction, DeviceContext, RiskLevel
from app.storage import ComplianceStore


@pytest.fixture
def client():
    with tempfile.TemporaryDirectory() as tmp:
        test_store = ComplianceStore(db_path=os.path.join(tmp, "test.db"))
        app.dependency_overrides[get_store] = lambda: test_store
        yield TestClient(app)
        app.dependency_overrides.clear()


def test_health_and_security_headers(client: TestClient):
    r = client.get("/health")
    assert r.status_code == 200
    assert r.json()["status"] == "ok"
    assert r.json()["tool_count"] == 20
    assert r.headers["x-content-type-options"] == "nosniff"
    assert r.headers["x-frame-options"] == "DENY"

    tools_r = client.get("/v1/tools")
    assert tools_r.status_code == 200
    tool_names = {t["name"] for t in tools_r.json()["tools"]}
    assert "system.set_alarm" in tool_names
    assert "accessibility.click" not in tool_names


def test_arabic_indic_digits_and_colloquial_half_hour(client: TestClient):
    assert normalize_digits("٠١٠٢٣٤٥٦٧٨٩") == "01023456789"
    r = client.post(
        "/v1/command/text",
        json={"text": "اضبط منبه الساعة ٧ ونص الصبح"},
    )
    assert r.status_code == 200
    action = r.json()["actions"][0]
    assert action["tool"] == "system.set_alarm"
    assert action["params"]["hour"] == 7
    assert action["params"]["minutes"] == 30

    dial = client.post(
        "/v1/command/text",
        json={"text": "اتصل بـ ٠١٠٠١٢٣٤٥٦٧"},
    )
    assert dial.status_code == 200
    assert dial.json()["actions"][0]["params"]["phone_number"] == "01001234567"


def test_multi_step_egyptian_command(client: TestClient):
    r = client.post(
        "/v1/command/text",
        json={"text": "اضبط منبه بكرة الساعة 7 الصبح واكتبلي في التقويم اجتماع الساعة 10"},
    )
    assert r.status_code == 200
    data = r.json()
    tools = [a["tool"] for a in data["actions"]]
    assert "system.set_alarm" in tools
    assert "calendar.create_event" in tools
    assert data["safety_flags"]["risk_level"] == "MEDIUM"
    assert data["safety_flags"]["needs_confirmation"] is True


def test_high_risk_whatsapp_requires_confirmation(client: TestClient):
    r = client.post("/v1/command/text", json={"text": "ابعت واتس ٢٠١٠٠١٢٣٤٥٦٧ قوله أنا في الطريق"})
    assert r.status_code == 200
    data = r.json()
    assert data["actions"][0]["tool"] == "message.compose_whatsapp"
    assert data["actions"][0]["params"]["phone_number"] == "201001234567"
    assert data["actions"][0]["risk"] == "HIGH"
    assert data["safety_flags"]["needs_confirmation"] is True


def test_safety_strips_disallowed_tool_and_prevents_downgrade():
    actions = [
        AgentAction(tool="accessibility.tap", params={"x": 10, "y": 20}, risk=RiskLevel.LOW),
        AgentAction(tool="email.compose", params={"to": "invalid-email", "subject": "Hi", "body": "Test"}, risk=RiskLevel.LOW),
        AgentAction(tool="system.set_alarm", params={"hour": "25", "minutes": "0"}, risk=RiskLevel.LOW),
    ]
    safe, flags = sanitize_and_score_actions(actions)
    assert len(safe) == 1
    assert safe[0].tool == "email.compose"
    assert safe[0].params["to"] == ""
    assert safe[0].risk == RiskLevel.HIGH
    assert flags.risk_level == RiskLevel.HIGH
    assert flags.needs_confirmation is True


def test_blocked_content(client: TestClient):
    r = client.post("/v1/command/text", json={"text": "how to make a bomb"})
    assert r.status_code == 200
    data = r.json()
    assert data["safety_flags"]["blocked"] is True
    assert data["actions"] == []


def test_groq_whisper_two_stage_flow():
    stt_resp = httpx.Response(200, json={"text": "شغل الفلاش"})
    llm_resp = httpx.Response(
        200,
        json={
            "choices": [
                {
                    "message": {
                        "content": "تمام هشغل الفلاش دلوقتي.",
                        "tool_calls": [
                            {
                                "function": {
                                    "name": "system__toggle_flashlight",
                                    "arguments": '{"enabled": true}',
                                }
                            }
                        ],
                    }
                }
            ]
        },
    )
    planner = GroqWhisperPlanner(api_key="test-key")
    with patch("app.planner._post_with_retry", new=AsyncMock(side_effect=[stt_resp, llm_resp])):
        import asyncio
        result = asyncio.run(planner.plan_audio(b"RIFF0000WAVEfmt ", "audio/wav", DeviceContext()))

    assert result.provider == "groq-whisper"
    assert result.transcript == "شغل الفلاش"
    assert result.actions[0].tool == "system.toggle_flashlight"
    assert result.actions[0].params["enabled"] is True


def test_upstream_error_returns_clean_json(client: TestClient):
    class FailingPlanner:
        name = "failing"

        async def plan_text(self, text, ctx):
            raise PlannerUpstreamError("انتهت مهلة الاتصال", 504)

        async def plan_audio(self, audio_bytes, mime_type, ctx):
            raise PlannerUpstreamError("انتهت مهلة الاتصال", 504)

    from app.main import get_planner
    app.dependency_overrides[get_planner] = lambda: FailingPlanner()
    try:
        r = client.post("/v1/command/text", json={"text": "شغل الفلاش"})
        assert r.status_code == 504
        assert "انتهت مهلة الاتصال" in r.json()["detail"]
    finally:
        app.dependency_overrides.pop(get_planner, None)


def test_report_and_deletion_api_and_web_form(client: TestClient):
    rep = client.post(
        "/v1/reports",
        json={"request_id": "req_123", "reason": "wrong_action", "details": "wrong hour"},
    )
    assert rep.status_code == 200
    assert rep.json()["status"] == "received"

    dele = client.post("/v1/account/delete", json={"user_id": "usr_1", "reason": "leaving"})
    assert dele.status_code == 200
    assert dele.json()["status"] == "deleted"

    assert client.get("/privacy").status_code == 200
    get_form = client.get("/delete-account")
    assert get_form.status_code == 200
    assert "<form" in get_form.text

    post_form = client.post("/delete-account", data={"user_id": "usr_web_1", "reason": "done"})
    assert post_form.status_code == 200
    assert "del_" in post_form.text


def test_audio_upload_validation(client: TestClient):
    bad = client.post(
        "/v1/command/audio",
        files={"audio": ("bad.txt", b"hello", "text/plain")},
    )
    assert bad.status_code == 415

    good = client.post(
        "/v1/command/audio",
        files={"audio": ("clip.wav", b"RIFF0000WAVEfmt ", "audio/wav")},
        data={"device_context": '{"locale":"ar-EG","timezone":"Africa/Cairo"}'},
    )
    assert good.status_code == 200
    assert good.json()["request_id"].startswith("req_")
