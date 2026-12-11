# Security Policy

## Supported Versions

Only the current release series is supported with security updates:

| Version | Supported |
| --- | --- |
| `0.1.x` | Yes |
| `< 0.1.0` (development snapshots) | No |

## Reporting a Vulnerability

Please **do not** open a public GitHub issue for suspected security vulnerabilities.

Instead, report vulnerabilities privately through GitHub Security Advisories for this repository:

- **GitHub Private Vulnerability Reporting:** https://github.com/uvv-01/cyphal-j/security/advisories/new

When reporting, include:

1. A clear description of the issue and affected component (for example `io.github.cyphalj.*` transport/DSDL runtime classes or `tools/dsdl-java-generator`).
2. Minimal reproduction steps, frame bytes, or `.dsdl` input where applicable.
3. The Java runtime version, Cyphal-J version (`0.1.0`), and environment details.

## Scope Notes

- `cyphal-j` (`io.github.uvv-01:cyphal-j`) runs purely on Java `java.base` with no network sockets, native JNI libraries, or bundled CAN hardware drivers.
- Build-time DSDL parsing executes locally via `pydsdl` and `Jinja2` (`tools/dsdl-java-generator/`); callers are responsible for validating untrusted `.dsdl` schema inputs at build time and enforcing frame/node trust boundaries in any user-supplied `CanDriver` implementation.
