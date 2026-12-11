"""Generate Java for a deliberately small DSDL subset. Author: Yuvraj Singh."""

from __future__ import annotations

import argparse
import re
from dataclasses import dataclass, replace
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
UNION_RESERVED_FIELD_NAMES = GENERATED_METHOD_NAMES | frozenset("tag variant".split())


def is_java_identifier(value: str) -> bool:
    return bool(JAVA_IDENTIFIER.fullmatch(value)) and value not in JAVA_RESERVED_WORDS


def _to_pascal_case(name: str) -> str:
    parts = [part for part in name.split("_") if part]
    if not parts:
        return name
    return "".join(part[0].upper() + part[1:] for part in parts)


def _to_enum_name(name: str) -> str:
    return name.upper()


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
    composite_is_delimited: bool = False
    composite_has_serialized_size_method: bool = False
    is_boolean: bool = False
    java_type: str = "long"
    pascal_name: str = ""
    enum_name: str = ""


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
    is_union: bool = False
    tag_bit_length: Optional[int] = None
    is_delimited: bool = False
    extent_bytes: Optional[int] = None


def _describe_primitive_field(
    dsdl_type: pydsdl.CompositeType,
    field_name: str,
    data_type: pydsdl.SerializableType,
    array_length: Optional[int] = None,
    max_length: Optional[int] = None,
    length_bit_length: Optional[int] = None,
) -> Field:
    is_array = array_length is not None or max_length is not None
    if isinstance(data_type, pydsdl.BooleanType):
        if data_type.alignment_requirement != 1 or data_type.bit_length != 1:
            raise ValueError(
                f"Unsupported boolean field layout for {dsdl_type.full_name}.{field_name}: {data_type}"
            )
        return Field(
            name=field_name,
            bit_length=1,
            signed=False,
            minimum=None,
            maximum=None,
            array_length=array_length,
            max_length=max_length,
            length_bit_length=length_bit_length,
            is_boolean=True,
            java_type="boolean[]" if is_array else "boolean",
        )
    if not isinstance(data_type, (pydsdl.SignedIntegerType, pydsdl.UnsignedIntegerType)):
        kind = "array element" if is_array else "field"
        raise ValueError(
            f"Only fixed-width integer or boolean {kind}s are supported in this PoC: "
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
        is_boolean=False,
        java_type="long[]" if is_array else "long",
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
        return _describe_primitive_field(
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
        return _describe_primitive_field(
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
        if nested.is_delimited:
            assert nested.extent_bytes is not None
            comp_min = 4
            comp_max = 4 + nested.extent_bytes
            comp_var = True
        else:
            comp_min = nested.min_serialized_size
            comp_max = nested.max_serialized_size
            comp_var = nested.has_variable_fields
        return Field(
            name=attribute.name,
            bit_length=None,
            signed=None,
            minimum=None,
            maximum=None,
            composite_java_type=_java_type_ref(parent_package, nested.package_name, nested.type_name),
            composite_min_size=comp_min,
            composite_max_size=comp_max,
            composite_variable_size=comp_var,
            composite_is_delimited=nested.is_delimited,
            composite_has_serialized_size_method=nested.has_variable_fields,
            java_type=_java_type_ref(parent_package, nested.package_name, nested.type_name),
        )
    return _describe_primitive_field(parent_type, attribute.name, data_type)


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


def _compute_union_bit_bounds(tag_bit_length: int, fields: list[Field]) -> tuple[int, int]:
    min_bits: Optional[int] = None
    max_bits: Optional[int] = None
    for field in fields:
        if field.composite_java_type is not None:
            aligned_tag = ((tag_bit_length + 7) // 8) * 8
            variant_min = aligned_tag + field.composite_min_size * 8
            variant_max = aligned_tag + field.composite_max_size * 8
        elif field.max_length is not None:
            variant_min = tag_bit_length + field.length_bit_length
            variant_max = tag_bit_length + field.length_bit_length + field.max_length * field.bit_length
        elif field.array_length is not None:
            width = field.array_length * field.bit_length
            variant_min = tag_bit_length + width
            variant_max = tag_bit_length + width
        else:
            variant_min = tag_bit_length + field.bit_length
            variant_max = tag_bit_length + field.bit_length
        min_bits = variant_min if min_bits is None else min(min_bits, variant_min)
        max_bits = variant_max if max_bits is None else max(max_bits, variant_max)
    assert min_bits is not None and max_bits is not None
    return min_bits, max_bits


def describe_type(
    dsdl_type: pydsdl.CompositeType,
    nested_types: Optional[dict[str, Type]] = None,
    package_override: Optional[str] = None,
    name_override: Optional[str] = None,
) -> Type:
    cache = nested_types if nested_types is not None else {}
    if isinstance(dsdl_type, pydsdl.DelimitedType):
        delim_header = dsdl_type.delimiter_header_type
        if not isinstance(delim_header, pydsdl.UnsignedIntegerType) or delim_header.bit_length != 32:
            raise ValueError(f"Unsupported delimiter header type for {dsdl_type.full_name}: {delim_header}")
        if dsdl_type.extent % 8 != 0 or dsdl_type.extent // 8 > 0x7FFFFFFF:
            raise ValueError(f"Extent out of supported Java bounds for {dsdl_type.full_name}: {dsdl_type.extent}")
        extent_bytes = int(dsdl_type.extent // 8)
        expected_min_bits = 32
        expected_max_bits = 32 + extent_bytes * 8
        if int(dsdl_type.bit_length_set.min) != expected_min_bits or int(dsdl_type.bit_length_set.max) != expected_max_bits:
            raise ValueError(
                f"Unexpected delimited bit length set for {dsdl_type.full_name}: "
                f"expected [{expected_min_bits}, {expected_max_bits}], got {dsdl_type.bit_length_set}"
            )
        inner = describe_type(
            dsdl_type.inner_type,
            nested_types=cache,
            package_override=package_override,
            name_override=name_override,
        )
        return replace(inner, is_delimited=True, extent_bytes=extent_bytes)

    is_union = isinstance(dsdl_type, pydsdl.UnionType)
    if not isinstance(dsdl_type, (pydsdl.StructureType, pydsdl.UnionType)):
        raise ValueError(f"Only DSDL structures, unions, and delimited types are supported in this PoC: {dsdl_type.full_name}")
    default_package, default_name = _composite_name_parts(dsdl_type)
    package_name = package_override if package_override is not None else default_package
    type_name = name_override if name_override is not None else default_name
    if not package_name or not all(is_java_identifier(part) for part in [*package_name.split("."), type_name]):
        raise ValueError(f"Java identifier mapping is not implemented for {package_name}.{type_name}")

    raw_fields: list[Field] = []
    for attribute in dsdl_type.attributes:
        # Constants are attributes too, but are not serialized fields.
        if not isinstance(attribute, pydsdl.Field):
            continue
        if is_union and isinstance(attribute, pydsdl.PaddingField):
            raise ValueError(f"Padding fields are not supported inside unions: {dsdl_type.full_name}")
        raw_fields.append(_describe_field(dsdl_type, package_name, attribute, cache))

    tag_bit_length: Optional[int] = None
    if is_union:
        tag_field = dsdl_type.tag_field_type
        if not isinstance(tag_field, pydsdl.UnsignedIntegerType) or tag_field.bit_length not in (8, 16, 32):
            raise ValueError(f"Unsupported union tag type for {dsdl_type.full_name}: {tag_field}")
        if not raw_fields or len(raw_fields) > 0x7FFFFFFF:
            raise ValueError(f"Unsupported union alternative count for {dsdl_type.full_name}: {len(raw_fields)}")
        tag_bit_length = int(tag_field.bit_length)
        seen_pascal: set[str] = set()
        seen_enum: set[str] = set()
        fields: list[Field] = []
        for field in raw_fields:
            if field.name in UNION_RESERVED_FIELD_NAMES:
                raise ValueError(f"Union field name collides with generated/Object method name: {field.name!r}")
            pascal_name = _to_pascal_case(field.name)
            enum_name = _to_enum_name(field.name)
            if not is_java_identifier(pascal_name) or pascal_name in seen_pascal or enum_name in seen_enum:
                raise ValueError(f"Union field names map ambiguously in {dsdl_type.full_name}: {field.name!r}")
            seen_pascal.add(pascal_name)
            seen_enum.add(enum_name)
            fields.append(replace(field, pascal_name=pascal_name, enum_name=enum_name))
        min_bits, max_bits = _compute_union_bit_bounds(tag_bit_length, fields)
    else:
        fields = raw_fields
        min_bits, max_bits = _compute_bit_bounds(fields)

    if max_bits > 0x7FFFFFFF:
        raise ValueError(
            f"Maximum bit length exceeds Java int offset bounds for {dsdl_type.full_name}: {max_bits}"
        )
    min_serialized_size = (min_bits + 7) // 8
    max_serialized_size = (max_bits + 7) // 8
    has_composite_fields = any(field.composite_java_type is not None for field in fields)
    has_variable_fields = (
        min_serialized_size != max_serialized_size
        or any(field.max_length is not None or field.composite_variable_size for field in fields)
    )
    fixed_bit_length = (
        0
        if (is_union or has_composite_fields)
        else sum(
            field.bit_length * (field.array_length if field.array_length is not None else 1)
            for field in fields
            if field.max_length is None
        )
    )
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
        is_union=is_union,
        tag_bit_length=tag_bit_length,
    )


def describe_service(
    dsdl_type: pydsdl.ServiceType,
    nested_types: Optional[dict[str, Type]] = None,
) -> tuple[Type, Type]:
    cache = nested_types if nested_types is not None else {}
    package_name, base_name = _composite_name_parts(dsdl_type)
    request_type = describe_type(
        dsdl_type.request_type,
        nested_types=cache,
        package_override=package_name,
        name_override=f"{base_name}Request",
    )
    response_type = describe_type(
        dsdl_type.response_type,
        nested_types=cache,
        package_override=package_name,
        name_override=f"{base_name}Response",
    )
    return request_type, response_type


def load_types(dsdl_root: Path) -> list[Type]:
    parsed = pydsdl.read_namespace(dsdl_root)
    nested_types: dict[str, Type] = {}
    result: list[Type] = []
    for item in parsed:
        if isinstance(item, pydsdl.ServiceType):
            req, res = describe_service(item, nested_types=nested_types)
            result.extend((req, res))
        else:
            result.append(describe_type(item, nested_types=nested_types))
    names = [(item.package_name, item.type_name) for item in result]
    if len(names) != len(set(names)):
        raise ValueError("Multiple DSDL types map to the same Java class name in this PoC")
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
    structure_template = environment.get_template("structure.java.j2")
    union_template = environment.get_template("union.java.j2")
    generated: list[Path] = []
    for dsdl_type in load_types(dsdl_root):
        package_path = Path(*dsdl_type.package_name.split("."))
        destination = output_dir / package_path / f"{dsdl_type.type_name}.java"
        destination.parent.mkdir(parents=True, exist_ok=True)
        template = union_template if dsdl_type.is_union else structure_template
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
