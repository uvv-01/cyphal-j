"""Generate Java for a deliberately small DSDL subset. Author: Yuvraj Singh."""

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


def _java_type_ref(current_package: str, target_package: str, target_name: str) -> str:
    if current_package == target_package:
        return target_name
    return f"{target_package}.{target_name}"


def _composite_name_parts(dsdl_type: pydsdl.CompositeType) -> tuple[str, str]:
    package_name = ".".join(dsdl_type.namespace_components)
    type_name = dsdl_type.short_name
    if not package_name or not all(is_java_identifier(part) for part in [*package_name.split("."), type_name]):
        raise ValueError(f"Java identifier mapping is not implemented for {dsdl_type.full_name}")
    return package_name, type_name


@dataclass(frozen=True)
class Field:
    name: str
    bit_length: Optional[int]
    signed: Optional[bool]
    minimum: Optional[int]
    maximum: Optional[int]
    array_length: Optional[int] = None
    max_length: Optional[int] = None
    length_bit_length: Optional[int] = None
    composite_java_type: Optional[str] = None
    composite_min_size: Optional[int] = None
    composite_max_size: Optional[int] = None
    composite_variable_size: bool = False


@dataclass(frozen=True)
class Type:
    package_name: str
    type_name: str
    source_path: str
    serialized_size: int
    min_serialized_size: int
    max_serialized_size: int
    has_variable_fields: bool
    has_composite_fields: bool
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


def _describe_field(
    parent_type: pydsdl.CompositeType,
    parent_package: str,
    attribute: pydsdl.Field,
    nested_types: dict[str, Type],
) -> Field:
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
                f"{parent_type.full_name}.{attribute.name} ({data_type.alignment_requirement}-bit alignment)"
            )
        if data_type.capacity < 1 or data_type.capacity > 0x7FFFFFFF:
            raise ValueError(
                f"Fixed-length array capacity out of supported Java bounds: "
                f"{parent_type.full_name}.{attribute.name} ({data_type.capacity})"
            )
        return _describe_integer_field(
            parent_type,
            attribute.name,
            data_type.element_type,
            array_length=int(data_type.capacity),
        )
    if isinstance(data_type, pydsdl.VariableLengthArrayType):
        if attribute.name in GENERATED_METHOD_NAMES:
            raise ValueError(
                f"Array field name collides with generated/Object method name: {attribute.name!r}"
            )
        if data_type.alignment_requirement != 1:
            raise ValueError(
                f"Only 1-bit-aligned variable-length arrays are supported in this PoC: "
                f"{parent_type.full_name}.{attribute.name} ({data_type.alignment_requirement}-bit alignment)"
            )
        if data_type.capacity < 1 or data_type.capacity > 0x7FFFFFFF:
            raise ValueError(
                f"Variable-length array capacity out of supported Java bounds: "
                f"{parent_type.full_name}.{attribute.name} ({data_type.capacity})"
            )
        length_field = data_type.length_field_type
        if not isinstance(length_field, pydsdl.UnsignedIntegerType) or length_field.bit_length not in (8, 16, 32, 64):
            raise ValueError(
                f"Unsupported variable-length array prefix type: "
                f"{parent_type.full_name}.{attribute.name} ({length_field})"
            )
        return _describe_integer_field(
            parent_type,
            attribute.name,
            data_type.element_type,
            max_length=int(data_type.capacity),
            length_bit_length=int(length_field.bit_length),
        )
    if isinstance(data_type, pydsdl.CompositeType):
        if data_type.alignment_requirement != 8:
            raise ValueError(
                f"Only 8-bit-aligned nested composite fields are supported: "
                f"{parent_type.full_name}.{attribute.name} ({data_type.alignment_requirement}-bit alignment)"
            )
        key = data_type.full_name_and_version if hasattr(data_type, "full_name_and_version") else str(data_type)
        nested = nested_types.get(key)
        if nested is None:
            nested = describe_type(data_type, nested_types=nested_types)
            nested_types[key] = nested
        return Field(
            name=attribute.name,
            bit_length=None,
            signed=None,
            minimum=None,
            maximum=None,
            composite_java_type=_java_type_ref(parent_package, nested.package_name, nested.type_name),
            composite_min_size=nested.min_serialized_size,
            composite_max_size=nested.max_serialized_size,
            composite_variable_size=nested.has_variable_fields,
        )
    return _describe_integer_field(parent_type, attribute.name, data_type)


def _compute_bit_bounds(fields: list[Field]) -> tuple[int, int]:
    min_bits = 0
    max_bits = 0
    for field in fields:
        if field.composite_java_type is not None:
            min_bits = ((min_bits + 7) // 8) * 8 + field.composite_min_size * 8
            max_bits = ((max_bits + 7) // 8) * 8 + field.composite_max_size * 8
        elif field.max_length is not None:
            min_bits += field.length_bit_length
            max_bits += field.length_bit_length + field.max_length * field.bit_length
        elif field.array_length is not None:
            width = field.array_length * field.bit_length
            min_bits += width
            max_bits += width
        else:
            min_bits += field.bit_length
            max_bits += field.bit_length
    return min_bits, max_bits


def describe_type(
    dsdl_type: pydsdl.CompositeType,
    nested_types: Optional[dict[str, Type]] = None,
) -> Type:
    if not isinstance(dsdl_type, pydsdl.StructureType):
        raise ValueError(f"Only DSDL structures are supported in this PoC: {dsdl_type.full_name}")

    cache = nested_types if nested_types is not None else {}
    package_name, type_name = _composite_name_parts(dsdl_type)

    fields: list[Field] = []
    for attribute in dsdl_type.attributes:
        # Constants are attributes too, but are not serialized fields.
        if not isinstance(attribute, pydsdl.Field):
            continue
        fields.append(_describe_field(dsdl_type, package_name, attribute, cache))

    has_composite_fields = any(field.composite_java_type is not None for field in fields)
    has_variable_fields = any(
        field.max_length is not None or field.composite_variable_size for field in fields
    )
    fixed_bit_length = (
        0
        if has_composite_fields
        else sum(
            field.bit_length * (field.array_length if field.array_length is not None else 1)
            for field in fields
            if field.max_length is None
        )
    )
    min_bits, max_bits = _compute_bit_bounds(fields)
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
        has_composite_fields=has_composite_fields,
        fixed_bit_length=fixed_bit_length,
        fields=tuple(fields),
    )


def load_types(dsdl_root: Path) -> list[Type]:
    parsed = pydsdl.read_namespace(dsdl_root)
    nested_types: dict[str, Type] = {}
    result = [describe_type(item, nested_types=nested_types) for item in parsed]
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
