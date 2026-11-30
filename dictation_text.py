"""Smart keyboard-style spacing for dictated text insertion."""

from __future__ import annotations

_OPENERS = "([{<\u00ab\u201c\u2018"
_CLOSING_START = ".,!?;:\u2026)]}>\u00bb\u201d\u2019%"
_CLOSING_AFTER_QUOTE = ".,!?;:\u2026)]}"


def _opens_something(before: str) -> bool:
    last = before[-1]
    if last in _OPENERS:
        return True
    # A straight quote opens when it starts the box or follows whitespace or an opener:
    # `say "` vs `said."`.
    if last in ('"', "'"):
        if len(before) < 2:
            return True
        prev = before[-2]
        return prev.isspace() or prev in _OPENERS
    return False


def _closes_quote(after: str) -> bool:
    """Return True when a straight quote right after the caret closes a quote."""
    first = after[0]
    if first not in ('"', "'"):
        return False
    if len(after) == 1:
        return True
    nxt = after[1]
    return nxt.isspace() or nxt in _CLOSING_AFTER_QUOTE


def format_dictation_insert(
    before: str | None,
    spoken: str,
    after: str | None,
    *,
    suppress_trailing_space: bool = False,
) -> str:
    """Format dictated text with leading/trailing spaces like a smart keyboard.

    - Leading space when ``before`` is known and ends in a word or closing
      punctuation, never at the start of the field, after whitespace or an
      opener/opening quote, or before dictated text starting with closing
      punctuation. When ``before`` is ``None`` (unknown), no leading space is
      guessed.
    - Trailing space so typing or dictating again continues cleanly, unless
      ``after`` already starts with whitespace, closing punctuation, or a
      closing quote — or ``suppress_trailing_space`` is True at the end of the
      field (or when ``after`` is unknown).
    """
    words = str(spoken or "").replace("\r\n", "\n").replace("\r", "\n").strip()
    if not words:
        return ""

    if (
        before
        and not before[-1].isspace()
        and not _opens_something(before)
        and words[0] not in _CLOSING_START
    ):
        lead = " "
    else:
        lead = ""

    if after is None:
        tail = "" if suppress_trailing_space else " "
    elif suppress_trailing_space and not after:
        tail = ""
    elif after and (
        after[0].isspace()
        or after[0] in _CLOSING_START
        or _closes_quote(after)
    ):
        tail = ""
    else:
        tail = " "

    return f"{lead}{words}{tail}"
