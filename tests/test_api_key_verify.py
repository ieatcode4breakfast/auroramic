"""Unit tests for Groq API key validation, verification error handling, and log redaction."""

from __future__ import annotations

import logging
import sys
import types
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import MagicMock, patch

APP_DIR = Path(__file__).resolve().parent.parent
if str(APP_DIR) not in sys.path:
    sys.path.insert(0, str(APP_DIR))


def _install_missing_stubs() -> None:
    """Provide lightweight stubs on Linux when Windows/audio/HTTP deps are absent."""
    if "dotenv" not in sys.modules:
        try:
            import dotenv  # noqa: F401
        except ModuleNotFoundError:
            dotenv_mod = types.ModuleType("dotenv")
            dotenv_mod.load_dotenv = lambda *a, **kw: False
            dotenv_mod.set_key = lambda *a, **kw: (True, "", "")
            sys.modules["dotenv"] = dotenv_mod

    if "httpx" not in sys.modules:
        try:
            import httpx  # noqa: F401
        except ModuleNotFoundError:
            httpx_mod = types.ModuleType("httpx")

            class _RequestError(Exception):
                pass

            class _TimeoutException(_RequestError):
                pass

            httpx_mod.RequestError = _RequestError
            httpx_mod.TimeoutException = _TimeoutException
            httpx_mod.Client = MagicMock()
            sys.modules["httpx"] = httpx_mod

    if sys.platform != "win32":
        if "recorder" not in sys.modules:
            recorder_mod = types.ModuleType("recorder")
            recorder_mod.AudioRecorder = MagicMock()
            sys.modules["recorder"] = recorder_mod
        if "typer" not in sys.modules:
            typer_mod = types.ModuleType("typer")
            typer_mod.TextTyper = MagicMock()
            sys.modules["typer"] = typer_mod
        if "ui" not in sys.modules:
            ui_mod = types.ModuleType("ui")
            ui_mod.FloatingMicUI = MagicMock()
            sys.modules["ui"] = ui_mod


_install_missing_stubs()

import main
from main import AuroraWhisperApp, _sanitize_error
from transcriber import GroqTranscriber, TranscriptionError


class ApiKeyVerifyTest(unittest.TestCase):
    def test_verify_api_key_rejects_non_ascii_spaces_and_control_chars(self) -> None:
        transcriber = GroqTranscriber(api_key="")
        bad_keys = [
            "",
            "   ",
            '""',
            "gsk_abc def",
            "gsk_abc\tdef",
            "gsk_abc\ndef",
            "gsk_abc\rdef",
            "“gsk_smart_quotes”",
            "gsk_non_ascii_é",
            "gsk_\x7f_del",
        ]
        for raw in bad_keys:
            with self.subTest(raw=raw):
                with self.assertRaises(TranscriptionError) as ctx:
                    transcriber.verify_api_key(raw)
                self.assertEqual(ctx.exception.user_message, "Invalid API key")

    def test_verify_api_key_catches_header_encoding_errors(self) -> None:
        transcriber = GroqTranscriber(api_key="")
        with patch("transcriber.httpx.Client") as mock_client_cls:
            mock_client = mock_client_cls.return_value.__enter__.return_value
            mock_client.get.side_effect = UnicodeEncodeError(
                "ascii", "bad", 0, 1, "ordinal not in range(128)"
            )
            with self.assertRaises(TranscriptionError) as ctx:
                transcriber.verify_api_key("gsk_valid_looking_key")
        self.assertEqual(ctx.exception.user_message, "Invalid API key")

    def test_sanitize_error_redacts_config_and_extra_secret(self) -> None:
        with patch.object(main.config, "GROQ_API_KEY", "gsk_saved_secret"):
            exc = RuntimeError("Failed with gsk_saved_secret and gsk_candidate_secret")
            sanitized = _sanitize_error(exc, extra_secret="gsk_candidate_secret")
        self.assertNotIn("gsk_saved_secret", sanitized)
        self.assertNotIn("gsk_candidate_secret", sanitized)
        self.assertIn("[REDACTED]", sanitized)

    def test_verify_and_save_api_key_error_sets_error_state_and_redacts_logs(self) -> None:
        fake_ui = SimpleNamespace(
            set_state=MagicMock(),
            root=SimpleNamespace(after=lambda _ms, fn: fn()),
        )
        fake_transcriber = SimpleNamespace(
            api_key="",
            verify_api_key=MagicMock(
                side_effect=TranscriptionError(
                    "Rejected candidate key gsk_unverified_123",
                    user_message="API key rejected",
                )
            ),
        )
        app = AuroraWhisperApp(
            recorder=MagicMock(),
            transcriber=fake_transcriber,
            typer=MagicMock(),
            ui_factory=lambda **_kw: fake_ui,
        )
        app.ui = fake_ui

        with self.assertLogs(app.logger, level=logging.ERROR) as logs:
            app._verify_and_save_api_key('"gsk_unverified_123"')

        fake_ui.set_state.assert_called_once_with("error", "API key rejected")
        joined = "\n".join(logs.output)
        self.assertNotIn("gsk_unverified_123", joined)
        self.assertIn("[REDACTED]", joined)

    def test_verify_and_save_api_key_unexpected_error_uses_fallback_message(self) -> None:
        fake_ui = SimpleNamespace(
            set_state=MagicMock(),
            root=SimpleNamespace(after=lambda _ms, fn: fn()),
        )
        fake_transcriber = SimpleNamespace(
            api_key="",
            verify_api_key=MagicMock(side_effect=RuntimeError("boom gsk_secret_xyz")),
        )
        app = AuroraWhisperApp(
            recorder=MagicMock(),
            transcriber=fake_transcriber,
            typer=MagicMock(),
            ui_factory=lambda **_kw: fake_ui,
        )
        app.ui = fake_ui

        with self.assertLogs(app.logger, level=logging.ERROR) as logs:
            app._verify_and_save_api_key("gsk_secret_xyz")

        fake_ui.set_state.assert_called_once_with("error", "Could not verify key")
        joined = "\n".join(logs.output)
        self.assertNotIn("gsk_secret_xyz", joined)
        self.assertIn("[REDACTED]", joined)


if __name__ == "__main__":
    unittest.main()
