# ADR-011: Project License — Apache License 2.0

- **Status:** Accepted for project-owned original material
- **Date:** 2026-12-01
- **Decision owner:** Yuvraj Singh
- **Scope:** Original Cyphal-J source code, project-authored documentation, build scripts, tests, and project-authored generator templates, except material expressly identified as third-party or separately licensed.

## Context

Cyphal-J is intended to be a reusable Java implementation and evaluation project for embedded and industrial environments. Potential users may need to inspect, modify, redistribute, and commercially integrate the library. The repository currently has no project license. A license choice must be explicit before public distribution and before external contributions are solicited.

The project also uses build/test tooling whose licenses differ from the project license. A project license must not be represented as relicensing third-party dependencies, protocol specifications, trademarks, or data-type definitions.

## Options considered

### MIT

Advantages:
- Very short and familiar permissive license.
- Simple attribution and warranty-disclaimer conditions.
- Broad commercial and redistribution permission.

Limitations:
- Does not contain an express patent license grant.
- Less explicit patent treatment for a project intended for industrial and embedded integration.

### Apache License 2.0

Advantages:
- Permissive source and binary redistribution.
- Express contributor patent license, subject to its terms and patent-litigation termination clause.
- Clear requirements for retaining notices and providing the license.
- Suitable for commercial integration without imposing a source-disclosure obligation on downstream users merely because they use the library.

Costs:
- Longer and more operationally demanding than MIT.
- Redistribution requires preserving notices and including the license.
- Modified files need prominent change notices under the license.
- Patent grant is limited to patent claims licensable by each contributor and necessarily infringed by that contribution; it is not a general patent clearance.
- Trademark rights are not granted.

### Copyleft alternatives (GPL/AGPL)

Not selected because the project's current objective is broad adoption as an embedded library, including integration into applications whose authors may not want the library's copyleft terms to apply to the combined distribution. This is a product-governance preference, not a claim that copyleft is unsuitable in general.

## Decision

Apply **Apache License 2.0 (SPDX: Apache-2.0)** to original project-owned Cyphal-J material.

Copyright notice: **Copyright 2026 Yuvraj Singh**.

The license is selected because it combines permissive commercial reuse with an express contributor patent-license framework. This is a better fit than MIT for a protocol library aimed at embedded/industrial adoption, while keeping downstream integration permissive.

## Scope exclusions and third-party material

This decision does not relicense:
- The Cyphal Specification, which is published under CC BY 4.0.
- Third-party DSDL definitions or data-type repositories, which retain their own license and attribution conditions.
- Third-party source code, generated artifacts, dependency files, or documentation copied into the repository in the future unless their rights and compatibility are separately reviewed.
- Cyphal, OpenCyphal, UAVCAN, or other third-party trademarks.

The project implements an open specification; it does not own the protocol or imply OpenCyphal endorsement.

## Dependency review snapshot

The current root Maven project has one direct dependency: JUnit Jupiter 5.14.3 with Maven test scope. JUnit is published under Eclipse Public License 2.0. It is a test/build dependency and is not intended to be included in the Cyphal-J runtime JAR. Its license remains applicable to JUnit itself.

Current Maven build plugins are Apache Maven components. Their plugin license is Apache License 2.0. Build plugins are build-time tools, not runtime dependencies of the library.

The DSDL PoC's pinned Python toolchain includes:
- PyDSDL 1.25.0 — MIT.
- Nunavut 3.1.1 — MIT.
- Jinja2 3.1.6 — BSD-3-Clause.
- MarkupSafe 3.0.4 — BSD-3-Clause.

These are build-time tools. They are not bundled into the Java runtime artifact. Jinja2 and MarkupSafe are also identified by Nunavut as bundled third-party software in its own distribution; Cyphal-J does not copy those libraries into its own repository or redistribute Nunavut itself.

This is a point-in-time review of the current dependency set, not an automated or exhaustive software bill of materials. Re-run license inventory when dependencies or versions change, before release, and before distributing an assembled binary bundle.

## Consequences

Positive:
- Repository has a clearly identified license for original project work.
- Commercial and embedded adopters can reuse and redistribute the original project under Apache-2.0 terms.
- Patent and contribution terms are more explicit than MIT.
- POM metadata can expose the selected license to artifact consumers.

Required:
- Preserve LICENSE and applicable copyright/attribution notices in source and binary distributions.
- Mark modified files when redistributing modified versions as required by Apache-2.0.
- Keep third-party materials under their own licenses and maintain a dependency/license inventory.
- Review external contributions for contributor authority and provenance; Apache-2.0 does not cure unclear ownership.
- Add a NOTICE file only if the project later includes material that requires NOTICE attribution or another concrete distribution need arises.
- Do not imply that this license covers the Cyphal specification or grants trademark rights.

## Verification and limitations

This ADR records the project's license decision and repository metadata. It is not legal advice, a patent search, a trademark clearance, or a determination that every future dependency or imported file is compatible. Before commercial release or accepting substantial third-party code, obtain appropriate legal review if needed.

## References

- Apache License 2.0: https://www.apache.org/licenses/LICENSE-2.0
- Apache licensing FAQ: https://www.apache.org/foundation/license-faq
- JUnit 5.14.3 release: https://github.com/junit-team/junit-framework/releases/tag/r5.14.3
- JUnit license: https://github.com/junit-team/junit-framework/blob/main/LICENSE.md
- PyDSDL 1.25.0: https://pypi.org/project/pydsdl/1.25.0/
- Nunavut 3.1.1: https://pypi.org/project/nunavut/3.1.1/
- Nunavut repository: https://github.com/OpenCyphal/nunavut
- Cyphal Specification license: https://specification.opencyphal.org/Cyphal_Specification.pdf
