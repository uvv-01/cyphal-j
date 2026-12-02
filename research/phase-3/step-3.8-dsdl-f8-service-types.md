# Step 3.8 F8: Service Request and Response Generation in DSDL PoC

**Author:** Yuvraj Singh

**Date:** 2026-12-02

**Status:** Implemented and verified in the standalone DSDL-to-Java PoC (Step 3.8 increment F8)

## Goal

Extend `tools/dsdl-java-poc/` to support DSDL service definitions (`pydsdl.ServiceType`), generating separate request and response Java classes (`<Service>Request` and `<Service>Response`) with full support for nested composites, F1–F7 constructs, deterministic regeneration, and zero modifications to the Step 3.7 CAN service transport layer.

## PyDSDL AST Findings (`pydsdl 1.25.0`)

- `pydsdl.ServiceType` exposes `request_type` and `response_type`, each of which may be a `StructureType`, `UnionType`, or `DelimitedType` (default non-`@sealed` sections wrap their inner struct/union in `DelimitedType`).
- `pydsdl.serialize` and `deserialize` reject `ServiceType` directly (`TypeError`) and operate independently on `service.request_type` and `service.response_type`.

## Design & Java Representation

- Fixture: [ServiceEcho.1.0.dsdl](../../tools/dsdl-java-poc/dsdl/poc/ServiceEcho.1.0.dsdl) featuring a `@sealed` request (`uint5 command`, `NestedLeaf.1.0 item`, `uint12[<=2] arguments`) and a delimited response (`uint8 status`, `NestedLeaf.1.0 echoed`, `uint8[<=4] data`, `@extent 192`).
- Generator ([generate.py](../../tools/dsdl-java-poc/generate.py)): adds `describe_service(dsdl_type)` mapping `request_type` and `response_type` into `<Service>Request.java` and `<Service>Response.java` in the service's package (allowing package-private access to `poc.BitCodec`), reusing `structure.java.j2`/`union.java.j2`, validating Java identifiers and collision uniqueness, and preserving F1–F7 generated classes byte-for-byte.

## Verification

- `generate.py`: preserved F1–F7 generated classes unchanged (`git diff --exit-code`) and generated `ServiceEchoRequest.java` and `ServiceEchoResponse.java`.
- `unittest` (`tests/test_poc.py`): 10/10 tests passed against PyDSDL request/response vectors, truncated/invalid-length inputs, class-name collision rejection, and unsupported request/response sections.
- `javac --release 8` compiled all generated classes (F1–F8) and passed `poc.PocVerification`.
- `.\mvnw.cmd --batch-mode --no-transfer-progress clean verify`: core Java 8 Maven suite passed with zero transport changes.
