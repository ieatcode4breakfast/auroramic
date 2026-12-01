# Security Policy

## Reporting a Vulnerability

If you discover a security vulnerability in **AuroraWhisper**, please **do not** disclose it in a public GitHub issue. Instead, report it privately using **GitHub Security Advisories / Private Vulnerability Reporting** on the repository's **Security** tab (or contact the repository maintainers privately).

Please include:

- A clear description of the issue and potential impact
- Steps to reproduce or a minimal proof of concept
- Platform (Windows or Android), OS version, Python/app version, and any relevant configuration details (with secrets removed)

We aim to acknowledge reports promptly and work with you on a fix before coordinated disclosure.

## Secret & Data Hygiene

- **Never commit `.env`, keystores, or API keys**: Keep your Groq key in `.env` (Windows) or private app storage (Android), keep signing keystores outside the repository, and never paste real API keys or bearer tokens into issues, pull requests, screenshots, or commit messages.
- **Never commit log files**: Local `*.log` files are ignored by `.gitignore`; review any logs carefully before sharing them in bug reports.
- **Key redaction**: `GroqTranscriber` and error sanitizers redact both the saved `GROQ_API_KEY` and any unverified candidate key before raising or logging runtime errors—please preserve this behavior in all changes.
