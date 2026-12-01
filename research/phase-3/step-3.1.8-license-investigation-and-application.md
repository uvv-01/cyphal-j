# Step 3.1.8 — License Investigation and Repository Licensing

**Project:** Cyphal-J  
**Status:** License decision and repository metadata implemented on the Step 3.1.8 task branch  
**Verdict:** GO for original project material; ongoing third-party review remains mandatory

## Objective

Select and apply a license to original Cyphal-J material after reviewing project goals, the current repository contents, the Java/Python build dependencies, and the separate licensing of the Cyphal specification.

## Repository and scope inspection

The current main branch was inspected recursively. It contains the project README, Phase 2 research/design records, and the Step 2.6 DSDL PoC (including project-authored schemas, templates, generator and test code). It did not contain an existing root LICENSE file. The Step 3.1.7 task branch also contains the Maven build and development documentation.

No third-party implementation source was intentionally copied into the project tree as part of this licensing step. This is a repository-level review, not a forensic provenance audit of every historical line or every generated file.

## Options evaluated

- **MIT:** Very permissive and simple, but contains no express patent license grant.
- **Apache-2.0:** Permissive commercial redistribution with express contributor copyright and patent grants, patent-litigation termination language, notice preservation, and modified-file notice requirements.
- **GPL/AGPL:** Copyleft alternatives. Not selected because the current goal is a broadly integrable embedded library for commercial and open-source applications. This is a project-governance preference, not a claim that copyleft is unsuitable in general.

## Decision

Selected **Apache License 2.0 (SPDX: Apache-2.0)** for original project-owned Cyphal-J material.

Copyright owner identified for original project material: **Yuvraj Singh**.

Rationale: Cyphal-J is intended for embedded and industrial integration. Apache-2.0 retains permissive commercial use while providing an express contributor patent license for patent claims meeting the license's defined scope. The patent grant is not a general patent clearance, and the license does not grant trademark rights.

## Files changed

1. `LICENSE` — Apache License 2.0 text.
2. `THIRD_PARTY_NOTICES.md` — point-in-time dependency and third-party material inventory.
3. `design/decisions/ADR-011-project-license-apache-2.0.md` — options, rationale, scope exclusions and consequences.
4. `pom.xml` — Maven `<licenses>` metadata declares Apache-2.0.
5. `README.md` — links the license and clarifies third-party scope.
6. `CONTRIBUTING.md` — contribution provenance and licensing expectations.
7. This report.

## Dependency review snapshot

### Java build/test

- JUnit Jupiter 5.14.3: Eclipse Public License 2.0, test scope. It is not intended to ship in the Cyphal-J runtime JAR.
- Maven Clean 3.5.0, Resources 3.5.0, Compiler 3.16.0, Surefire 3.6.1, JAR 3.5.1 and Enforcer 3.6.3: Apache Maven build plugins, identified as Apache-2.0. They are build-time tools, not runtime dependencies.

### DSDL PoC

- PyDSDL 1.25.0: MIT.
- Nunavut 3.1.1: MIT.
- Jinja2 3.1.6: BSD 3-clause.
- MarkupSafe 3.0.4: BSD 3-clause.

These are build-time Python tools and are not runtime dependencies of the Java library. Nunavut's 3.1.1 package metadata explicitly identifies Jinja2 3.1.6 and MarkupSafe 3.0.4 as bundled third-party software in Nunavut's own source distribution; Cyphal-J does not vendor those libraries.

This is a point-in-time inventory, not an exhaustive SBOM. Transitive dependency licenses and exact release artifacts must be rechecked before publishing or bundling dependencies.

## Explicit exclusions

The Cyphal Specification v1.0 is licensed under Creative Commons Attribution 4.0 International (CC BY 4.0). It is not relicensed by the Cyphal-J Apache-2.0 license. Third-party DSDL definitions, vendor data types, external source files, and trademarks retain their own terms. The specification says Cyphal is open for implementation, distribution and use; this does not transfer copyright in the specification to this project.

## Verification performed

- Confirmed absence of a root LICENSE on main before this step.
- Inspected the repository file inventory and current Maven/Python dependency pins.
- Checked the official Apache License 2.0 text and Apache guidance.
- Checked Maven Central metadata for JUnit Jupiter 5.14.3.
- Checked PyPI release metadata for PyDSDL 1.25.0, Nunavut 3.1.1, Jinja2 3.1.6 and MarkupSafe 3.0.4.
- Checked the Cyphal Specification v1.0's stated CC BY 4.0 license.
- Read back the files created and updated on the task branch.
- No runtime source behavior changed. CI will still run on the PR to detect accidental POM or documentation regressions.

## Continuing obligations and limitations

- Maintain the third-party inventory when dependencies change.
- Inspect transitive dependencies before release.
- Preserve Apache-2.0 license and notices in distributions.
- Add NOTICE only when required by material actually redistributed or a concrete attribution need arises.
- Review provenance and contributor authority for future external contributions.
- Seek qualified legal review for commercial release, patent questions, or uncertain third-party provenance.

This is not legal advice, a patent search, trademark clearance, or a guarantee that future third-party additions are compatible.

## Verdict

**GO — Step 3.1.8 completed for the current original project material.** Apache-2.0 is selected and applied in repository files on this task branch. Third-party components remain under their own licenses and require continuing review.
