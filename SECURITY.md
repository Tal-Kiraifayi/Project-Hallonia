# Security

## This repository holds no secrets

It holds references only: the name of a secret and the place it is kept, never its value. That goes for every file, example configurations included.

## Never put a secret value where others can read it

Not in an issue, a pull request, a commit, a log or a screenshot. This repository is public.

## If a secret leaks

Revoke it first. Then follow the leak response: [section 8 of the secrets management standard](https://github.com/Tal-Kiraifayi/Claude/blob/main/standards/secrets-management-standards.md#8-leak-response-incident-management). Removing the value from history comes after revoking it and does not replace it.

## Secrets project tier

Baseline. Set by the owner on 2026-12-08: "A", to "Hallonia's secrets project tier is **Baseline**: one line per onboarding item (met, or what's missing), per secrets standard §11 / ADR 0014". [Section 11 of the secrets management standard](https://github.com/Tal-Kiraifayi/Claude/blob/main/standards/secrets-management-standards.md) has every project meet its nine onboarding items whatever its tier; the tier sets how each is evidenced and traced. This file does not yet hold the one line for each item that the Baseline tier asks for, and it claims nothing about their state: the controls below are what is in place in this repository.

## Controls in place

These are on `main` as of 2026-12-07.

| Control | What it does | Where |
|---|---|---|
| Secret scanning and push protection | The forge scans the repository and refuses a push that holds a secret it recognises | Repository settings on GitHub |
| The `secret-scan` check | Scans the full history on every pull request and every push to `main`. Any finding fails it. It is a required check on `main` | [`.github/workflows/checks.yml`](.github/workflows/checks.yml); rules in [`.gitleaks.toml`](.gitleaks.toml) |
| Pre-commit hook | Scans staged changes before a commit. An early warning that each clone turns on for itself; it can be skipped, and the check above cannot | [`.githooks/pre-commit`](.githooks/pre-commit); how to turn it on is in the [README](README.md#build-and-check) |
| Rules for AI coding sessions | Sessions working in this repository are denied reading secret files with their file tools, and a hook refuses shell commands that name one | [`.claude/settings.json`](.claude/settings.json); [`.claude/hooks/`](.claude/hooks/) |

## How to report a vulnerability privately

Use GitHub's private vulnerability reporting: on this repository's **Security** tab, choose **Report a vulnerability**. The report is visible only to the maintainers. Do not open a public issue for a vulnerability, and do not put a secret value in the report.
