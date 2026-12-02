"""Generate Java for a deliberately small integer DSDL subset. Author: Yuvraj Singh."""

from __future__ import annotations

import argparse
import re
from dataclasses import dataclass
from pathlib import Path
from typing import Optional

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
GENERATED_METHOD_NAMES = frozenset(
    "serialize deserialize serializedSize toString hashCode equals getClass wait notify notifyAll clone finalize".split()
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
    array_length: Optional[int] = None
    max_length: Optional[int] = None
    length_bit_length: Optional[int] = None


@dataclass(frozen=True)
class Type:
    package_name: str
    type_name: str
    source_path: str
    serialized_size: int
    min_serialized_size: int
    max_serialized_size: int
    has_variable_fields: bool
    fixed_bit_length: int
    fields: tuple[Field, ...]


def _describe_integer_field(
    dsdl_type: pydsdl.CompositeType,
    field_name: str,
    data_type: pydsdl.SerializableType,
    array_length: Optional[int] = None,
    max_length: Optional[int] = None,
    length_bit_length: Optional[int] = None,
) -> Field:
    if not isinstance(data_type, (pydsdl.SignedIntegerType, pydsdl.UnsignedIntegerType)):
        kind = "array element" if (array_length is not None or max_length is not None) else "field"
        raise ValueError(
            f"Only fixed-width integer {kind}s are supported in this PoC: "
            f"{dsdl_type.full_name}.{field_name} ({data_type})"
        )
    if data_type.alignment_requirement != 1:
        raise ValueError(
            f"Only 1-bit-aligned integer fields are supported in this PoC: "
            f"{dsdl_type.full_name}.{field_name} ({data_type.alignment_requirement}-bit alignment)"
        )
    if data_type.bit_length > 32:
        raise ValueError(
            f"Integer fields wider than 32 bits are not supported in this PoC: "
            f"{dsdl_type.full_name}.{field_name} ({data_type.bit_length} bits)"
        )
    return Field(
        name=field_name,
        bit_length=data_type.bit_length,
        signed=isinstance(data_type, pydsdl.SignedIntegerType),
        minimum=int(data_type.inclusive_value_range.min),
        maximum=int(data_type.inclusive_value_range.max),
        array_length=array_length,
        max_length=max_length,
        length_bit_length=length_bit_length,
    )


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
        if not is_java_identifier(attribute.name):
            raise ValueError(f"Java field identifier mapping is not implemented for {attribute.name!r}")
        data_type = attribute.data_type
        if isinstance(data_type, pydsdl.FixedLengthArrayType):
            if attribute.name in GENERATED_METHOD_NAMES:
                raise ValueError(
                    f"Array field name collides with generated/Object method name: {attribute.name!r}"
                )
            if data_type.alignment_requirement != 1:
                raise ValueError(
                    f"Only 1-bit-aligned fixed-length arrays are supported in this PoC: "
                    f"{dsdl_type.full_name}.{attribute.name} ({data_type.alignment_requirement}-bit alignment)"
                )
            if data_type.capacity < 1 or data_type.capacity > 0x7FFFFFFF:
                raise ValueError(
                    f"Fixed-length array capacity out of supported Java bounds: "
                    f"{dsdl_type.full_name}.{attribute.name} ({data_type.capacity})"
                )
            fields.append(
                _describe_integer_field(
                    dsdl_type,
                    attribute.name,
                    data_type.element_type,
                    array_length=int(data_type.capacity),
                )
            )
        elif isinstance(data_type, pydsdl.VariableLengthArrayType):
            if attribute.name in GENERATED_METHOD_NAMES:
                raise ValueError(
                    f"Array field name collides with generated/Object method name: {attribute.name!r}"
                )
            if data_type.alignment_requirement != 1:
                raise ValueError(
                    f"Only 1-bit-aligned variable-length arrays are supported in this PoC: "
                    f"{dsdl_type.full_name}.{attribute.name} ({data_type.alignment_requirement}-bit alignment)"
                )
            if data_type.capacity < 1 or data_type.capacity > 0x7FFFFFFF:
                raise ValueError(
                    f"Variable-length array capacity out of supported Java bounds: "
                    f"{dsdl_type.full_name}.{attribute.name} ({data_type.capacity})"
                )
            length_field = data_type.length_field_type
            if not isinstance(length_field, pydsdl.UnsignedIntegerType) or length_field.bit_length not in (8, 16, 32, 64):
                raise ValueError(
                    f"Unsupported variable-length array prefix type: "
                    f"{dsdl_type.full_name}.{attribute.name} ({length_field})"
                )
            fields.append(
                _describe_integer_field(
                    dsdl_type,
                    attribute.name,
                    data_type.element_type,
                    max_length=int(data_type.capacity),
                    length_bit_length=int(length_field.bit_length),
                )
            )
        else:
            fields.append(_describe_integer_field(dsdl_type, attribute.name, data_type))

    has_variable_fields = any(field.max_length is not None for field in fields)
    fixed_bit_length = sum(
        field.bit_length * (field.array_length if field.array_length is not None else 1)
        for field in fields
        if field.max_length is None
    )
    min_bits = fixed_bit_length + sum(
        field.length_bit_length for field in fields if field.max_length is not None
    )
    max_bits = fixed_bit_length + sum(
        field.length_bit_length + field.max_length * field.bit_length
        for field in fields
        if field.max_length is not None
    )
    if max_bits > 0x7FFFFFFF:
        raise ValueError(
            f"Maximum bit length exceeds Java int offset bounds for {dsdl_type.full_name}: {max_bits}"
        )
    min_serialized_size = (min_bits + 7) // 8
    max_serialized_size = (max_bits + 7) // 8
    if int(dsdl_type.bit_length_set.min) != min_serialized_size * 8 or int(dsdl_type.bit_length_set.max) != max_serialized_size * 8:
        raise ValueError(
            f"Unexpected bit length set for {dsdl_type.full_name}: "
            f"expected [{min_serialized_size * 8}, {max_serialized_size * 8}], got {dsdl_type.bit_length_set}"
        )
    return Type(
        package_name=package_name,
        type_name=type_name,
        source_path=dsdl_type.source_file_path.name,
        serialized_size=max_serialized_size,
        min_serialized_size=min_serialized_size,
        max_serialized_size=max_serialized_size,
        has_variable_fields=has_variable_fields,
        fixed_bit_length=fixed_bit_length,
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
