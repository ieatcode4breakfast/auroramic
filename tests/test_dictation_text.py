"""Unit tests for smart keyboard-style dictation spacing."""

from __future__ import annotations

import sys
import unittest
from pathlib import Path

APP_DIR = Path(__file__).resolve().parent.parent
if str(APP_DIR) not in sys.path:
    sys.path.insert(0, str(APP_DIR))

from dictation_text import format_dictation_insert


class DictationTextSpacingTest(unittest.TestCase):
    def test_hermes_mini_spacing_cases(self) -> None:
        cases = [
            ("", "hello there", "", "hello there "),
            ("Hello", "how are you", "", " how are you "),
            ("Hello ", "how are you", "", "how are you "),
            ("Hello\n", "next line", "", "next line "),
            ("We ate,", "and then left", "", " and then left "),
            ("Done.", "Next thing", "", " Next thing "),
            ("Hello", ", world", "", ", world "),
            ("Hello", "?", "", "? "),
            ("(", "aside", ")", "aside"),
            ('say "', "hi", '"', "hi"),
            ('he said."', "Then", "", " Then "),
            ("one", "two", " three", " two"),
            ("I said", "hello", '"quoted"', " hello "),
            ("one", "two", "three", " two "),
            ("one ", "two", ".", "two"),
            ("", "  padded  ", "", "padded "),
            ("x", "   ", "", ""),
        ]
        for before, spoken, after, expected in cases:
            with self.subTest(before=before, spoken=spoken, after=after):
                self.assertEqual(
                    format_dictation_insert(before, spoken, after),
                    expected,
                )

    def test_suppress_trailing_space_at_end_of_field(self) -> None:
        self.assertEqual(
            format_dictation_insert("Hello", "world", "", suppress_trailing_space=True),
            " world",
        )
        self.assertEqual(
            format_dictation_insert("", "hello", "", suppress_trailing_space=True),
            "hello",
        )

    def test_suppress_trailing_space_keeps_separator_mid_sentence(self) -> None:
        self.assertEqual(
            format_dictation_insert("one", "two", "three", suppress_trailing_space=True),
            " two ",
        )

    def test_unknown_context_fallback(self) -> None:
        self.assertEqual(
            format_dictation_insert(None, "hello", None),
            "hello ",
        )
        self.assertEqual(
            format_dictation_insert(None, "hello", None, suppress_trailing_space=True),
            "hello",
        )
        self.assertEqual(
            format_dictation_insert(None, "   ", None),
            "",
        )

    def test_crlf_normalization(self) -> None:
        self.assertEqual(
            format_dictation_insert("", "one\r\ntwo\rthree", "", suppress_trailing_space=True),
            "one\ntwo\nthree",
        )


if __name__ == "__main__":
    unittest.main()
