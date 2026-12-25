from __future__ import annotations

import os
import sqlite3
import uuid
from datetime import datetime, timezone

from .config import settings
from .schemas import ReportRequest


class ComplianceStore:
    """Stores user AI-output reports and account deletion tickets (Play compliance)."""

    def __init__(self, db_path: str | None = None) -> None:
        self.db_path = db_path or settings.db_path
        parent = os.path.dirname(self.db_path)
        if parent:
            os.makedirs(parent, exist_ok=True)
        self._init_db()

    def _connect(self) -> sqlite3.Connection:
        conn = sqlite3.connect(self.db_path)
        conn.row_factory = sqlite3.Row
        return conn

    def _init_db(self) -> None:
        with self._connect() as conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS ai_reports (
                    report_id TEXT PRIMARY KEY,
                    request_id TEXT NOT NULL,
                    reason TEXT NOT NULL,
                    details TEXT,
                    reply_snippet TEXT,
                    created_at TEXT NOT NULL
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS deletion_requests (
                    ticket_id TEXT PRIMARY KEY,
                    user_id TEXT NOT NULL,
                    reason TEXT,
                    status TEXT NOT NULL,
                    created_at TEXT NOT NULL
                )
                """
            )

    def save_report(self, report: ReportRequest) -> str:
        report_id = f"rep_{uuid.uuid4().hex[:12]}"
        now = datetime.now(timezone.utc).isoformat()
        with self._connect() as conn:
            conn.execute(
                "INSERT INTO ai_reports (report_id, request_id, reason, details, reply_snippet, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                (report_id, report.request_id, report.reason, report.details, report.reply_snippet, now),
            )
        return report_id

    def record_deletion(self, user_id: str, reason: str = "") -> str:
        ticket_id = f"del_{uuid.uuid4().hex[:12]}"
        now = datetime.now(timezone.utc).isoformat()
        with self._connect() as conn:
            conn.execute(
                "INSERT INTO deletion_requests (ticket_id, user_id, reason, status, created_at) VALUES (?, ?, ?, ?, ?)",
                (ticket_id, user_id, reason, "deleted", now),
            )
        return ticket_id

    def count_reports(self) -> int:
        with self._connect() as conn:
            row = conn.execute("SELECT COUNT(*) AS cnt FROM ai_reports").fetchone()
            return int(row["cnt"])
