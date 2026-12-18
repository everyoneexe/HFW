# Security Policy

## Supported Versions

| Version | Supported |
|---------|-----------|
| 0.1.x   | ✅         |

## Reporting a Vulnerability

If you discover a security vulnerability in HFW, **please do not open a public issue.**

Instead, report it privately via [GitHub Security Advisories](https://github.com/everyoneexe/HFW/security/advisories/new) or email the maintainer directly.

You should receive a response within 72 hours. We will work with you to understand and address the issue before any public disclosure.

## Scope

HFW is an Xposed module that runs inside `system_server` with elevated privileges. Security issues in hook code, IPC handling, file I/O, and the SELinux policy module are all in scope.
