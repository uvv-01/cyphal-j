"""Generate Java for a deliberately small integer DSDL subset. Author: Yuvraj Singh."""

from __future__ import annotations

import argparse
import re
from dataclasses import dataclass
from pathlib import Path

import pydsdl
from jinja2 import Environment, FileSystemLoader, StrictUndefined


ROOT = Path(__file__).resolve().parent
TEMPLATE_DIR = ROOT / "templates"
DEFAULT_DSDL = ROOT / "dsdl" / "poc"
DEFAULT_OUTPUT = ROOT / "generated" / "java"
JAVA_IDENTIFIER = re.compile(r"[A-Za-z_$][A-Za-z0-9_$]*\Z")
JAVA_RESERVED_WORDS = frozenset(
    """abstract assert boolean break byte case catch char class const continue default do double else enum
    extends final finally float for goto if implements import instanceof int interface long native new package
    private protected public return short static strictfp super switch synchronized this throw throws transient
    try void volatile while true false null _ exports module open opens provides requires to transitive uses
    with yield record sealed permits var""".split()
)


def is_java_identifier(value: str) -> bool:
    return bool(JAVA_IDENTIFIER.fullmatch(value)) and value not in JAVA_RESERVED_WORDS


@dataclass(frozen=True)
class Field:
    name: str
    bit_length: int
    signed: bool
    minimum: int
    maximum: int


@dataclass(frozen=True)
class Type:
    package_name: str
    type_name: str
    source_path: str
    serialized_size: int
    fields: tuple[Field, ...]


def describe_type(dsdl_type: pydsdl.CompositeType) -> Type:
    if not isinstance(dsdl_type, pydsdl.StructureType):
        raise ValueError(f"Only DSDL structures are supported in this PoC: {dsdl_type.full_name}")

    package_name = ".".join(dsdl_type.namespace_components)
    type_name = dsdl_type.short_name
    if not all(is_java_identifier(part) for part in [*package_name.split("."), type_name]):
        raise ValueError(f"Java identifier mapping is not implemented for {dsdl_type.full_name}")

    fields: list[Field] = []
    for attribute in dsdl_type.attributes:
        # Constants are attributes too, but are not serialized fields.
        if not isinstance(attribute, pydsdl.Field):
            continue
        data_type = attribute.data_type
        if not isinstance(data_type, (pydsdl.SignedIntegerType, pydsdl.UnsignedIntegerType)):
            raise ValueError(
                f"Only fixed-width integer fields are supported in this PoC: "
                f"{dsdl_type.full_name}.{attribute.name} ({data_type})"
            )
        if data_type.alignment_requirement != 1:
            raise ValueError(
                f"Only 1-bit-aligned integer fields are supported in this PoC: "
                f"{dsdl_type.full_name}.{attribute.name} ({data_type.alignment_requirement}-bit alignment)"
            )
        if data_type.bit_length > 32:
            raise ValueError(
                f"Integer fields wider than 32 bits are not supported in this PoC: "
                f"{dsdl_type.full_name}.{attribute.name} ({data_type.bit_length} bits)"
            )
        if not is_java_identifier(attribute.name):
            raise ValueError(f"Java field identifier mapping is not implemented for {attribute.name!r}")
        fields.append(
            Field(
                name=attribute.name,
                bit_length=data_type.bit_length,
                signed=isinstance(data_type, pydsdl.SignedIntegerType),
                minimum=int(data_type.inclusive_value_range.min),
                maximum=int(data_type.inclusive_value_range.max),
            )
        )

    total_bits = sum(field.bit_length for field in fields)
    return Type(
        package_name=package_name,
        type_name=type_name,
        source_path=dsdl_type.source_file_path.name,
        serialized_size=(total_bits + 7) // 8,
        fields=tuple(fields),
    )


def load_types(dsdl_root: Path) -> list[Type]:
    parsed = pydsdl.read_namespace(dsdl_root)
    result = [describe_type(item) for item in parsed]
    names = [(item.package_name, item.type_name) for item in result]
    if len(names) != len(set(names)):
        raise ValueError("Multiple DSDL versions map to the same Java class name in this PoC")
    return result


def generate(dsdl_root: Path = DEFAULT_DSDL, output_dir: Path = DEFAULT_OUTPUT) -> list[Path]:
    environment = Environment(
        loader=FileSystemLoader(TEMPLATE_DIR),
        undefined=StrictUndefined,
        autoescape=False,
        trim_blocks=True,
        lstrip_blocks=True,
        keep_trailing_newline=True,
    )
    template = environment.get_template("structure.java.j2")
    generated: list[Path] = []
    for dsdl_type in load_types(dsdl_root):
        package_path = Path(*dsdl_type.package_name.split("."))
        destination = output_dir / package_path / f"{dsdl_type.type_name}.java"
        destination.parent.mkdir(parents=True, exist_ok=True)
        source = template.render(**dsdl_type.__dict__)
        with destination.open("w", encoding="utf-8", newline="\n") as stream:
            stream.write(source)
        generated.append(destination)
    return generated


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dsdl", type=Path, default=DEFAULT_DSDL)
    parser.add_argument("--out", type=Path, default=DEFAULT_OUTPUT)
    arguments = parser.parse_args()
    for path in generate(arguments.dsdl, arguments.out):
        print(path)


if __name__ == "__main__":
    main()
