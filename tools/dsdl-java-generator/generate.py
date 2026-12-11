"""Build-time Cyphal v1.0 DSDL-to-Java generator for Cyphal-J. Author: Yuvraj Singh."""

from __future__ import annotations

import argparse
import math
import re
import struct
from dataclasses import dataclass, replace
from pathlib import Path
from typing import Optional

import pydsdl
from jinja2 import Environment, FileSystemLoader, StrictUndefined


ROOT = Path(__file__).resolve().parent
TEMPLATE_DIR = ROOT / "templates"
DEFAULT_OUTPUT = ROOT.parent.parent / "target" / "generated-sources" / "dsdl"
RAW_IDENTIFIER = re.compile(r"[A-Za-z_][A-Za-z0-9_]*\Z")
JAVA_IDENTIFIER = re.compile(r"[A-Za-z_$][A-Za-z0-9_$]*\Z")
JAVA_RESERVED_WORDS = frozenset(
    """abstract assert boolean break byte case catch char class const continue default do double else enum
    extends final finally float for goto if implements import instanceof int interface long native new package
    private protected public return short static strictfp super switch synchronized this throw throws transient
    try void volatile while true false null _ exports module open opens provides requires to transitive uses
    with yield record sealed permits var""".split()
)
RESERVED_MEMBER_NAMES = frozenset(
    "serialize serializeTo deserialize serializedSize toString hashCode equals getClass wait notify notifyAll clone finalize".split()
)
UNION_RESERVED_MEMBER_NAMES = RESERVED_MEMBER_NAMES | frozenset("tag variant".split())
STATIC_MEMBER_NAMES = frozenset(
    "EXTENT_BYTES MIN_SERIALIZED_SIZE MAX_SERIALIZED_SIZE SERIALIZED_SIZE".split()
)
UNION_STATIC_MEMBER_NAMES = STATIC_MEMBER_NAMES | frozenset("TAG_BIT_LENGTH Variant".split())


def mangle_identifier(name: str, extra_reserved: frozenset[str] = frozenset()) -> str:
    if not RAW_IDENTIFIER.fullmatch(name):
        raise ValueError(f"Unsupported non-identifier DSDL name: {name!r}")
    if name in JAVA_RESERVED_WORDS or name in extra_reserved or name.startswith("_cj_"):
        mangled = f"{name}_"
    else:
        mangled = name
    if not JAVA_IDENTIFIER.fullmatch(mangled) or mangled in JAVA_RESERVED_WORDS or mangled in extra_reserved:
        raise ValueError(f"Unable to map DSDL identifier cleanly to Java: {name!r}")
    return mangled


def _to_pascal_case(name: str) -> str:
    trailing_underscore = name.endswith("_")
    parts = [part for part in name.rstrip("_").split("_") if part]
    if not parts:
        return name
    base = "".join(part[0].upper() + part[1:] for part in parts)
    return f"{base}_" if trailing_underscore else base


def _to_enum_name(name: str) -> str:
    return name.upper()


def _java_type_ref(current_package: str, target_package: str, target_name: str) -> str:
    if current_package == target_package:
        return target_name
    return f"{target_package}.{target_name}"


VERSION_NAMING_POLICIES = ("stable", "versioned")


def _composite_name_parts(
    dsdl_type: pydsdl.CompositeType,
    version_anchors: Optional[dict[str, tuple[int, int]]] = None,
    version_naming: str = "stable",
) -> tuple[str, str]:
    if version_naming not in VERSION_NAMING_POLICIES:
        raise ValueError(f"Unsupported version_naming policy {version_naming!r}; expected one of {VERSION_NAMING_POLICIES}")
    raw_package = dsdl_type.namespace_components
    package_parts = [mangle_identifier(part) for part in raw_package]
    if not package_parts:
        raise ValueError(f"Empty namespace for {dsdl_type.full_name}")
    short_base = mangle_identifier(dsdl_type.short_name, RESERVED_MEMBER_NAMES)
    version = dsdl_type.version
    ver_tuple = (int(version.major), int(version.minor))
    if version_naming == "versioned":
        type_name = mangle_identifier(f"{short_base}_{ver_tuple[0]}_{ver_tuple[1]}", RESERVED_MEMBER_NAMES)
    else:
        anchor = None if version_anchors is None else version_anchors.get(dsdl_type.full_name)
        if anchor is not None and ver_tuple != anchor:
            type_name = mangle_identifier(f"{short_base}_{ver_tuple[0]}_{ver_tuple[1]}", RESERVED_MEMBER_NAMES)
        else:
            type_name = short_base
    return ".".join(package_parts), type_name


@dataclass(frozen=True)
class Constant:
    name: str
    dsdl_name: str
    java_type: str
    java_literal: str


@dataclass(frozen=True)
class Field:
    name: str
    dsdl_name: str
    bit_length: Optional[int]
    signed: Optional[bool] = None
    minimum: Optional[int] = None
    maximum: Optional[int] = None
    skip_range_check: bool = False
    is_boolean: bool = False
    float_bits: Optional[int] = None
    is_padding: bool = False
    array_length: Optional[int] = None
    max_length: Optional[int] = None
    length_bit_length: Optional[int] = None
    composite_java_type: Optional[str] = None
    composite_min_size: Optional[int] = None
    composite_max_size: Optional[int] = None
    composite_variable_size: bool = False
    composite_is_delimited: bool = False
    composite_has_serialized_size_method: bool = False
    java_type: str = "long"
    element_java_type: str = "long"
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
    has_aligned_fields: bool
    fixed_bit_length: int
    fields: tuple[Field, ...]
    constants: tuple[Constant, ...] = ()
    is_union: bool = False
    tag_bit_length: Optional[int] = None
    is_delimited: bool = False
    extent_bytes: Optional[int] = None


def _describe_primitive_or_padding_field(
    dsdl_type: pydsdl.CompositeType,
    dsdl_name: str,
    java_name: str,
    data_type: pydsdl.SerializableType,
    array_length: Optional[int] = None,
    max_length: Optional[int] = None,
    length_bit_length: Optional[int] = None,
) -> Field:
    is_array = array_length is not None or max_length is not None

    if isinstance(data_type, pydsdl.BooleanType):
        if data_type.alignment_requirement != 1 or data_type.bit_length != 1:
            raise ValueError(f"Unsupported boolean layout: {dsdl_type.full_name}.{dsdl_name}")
        return Field(
            name=java_name,
            dsdl_name=dsdl_name,
            bit_length=1,
            signed=False,
            skip_range_check=True,
            is_boolean=True,
            array_length=array_length,
            max_length=max_length,
            length_bit_length=length_bit_length,
            java_type="boolean[]" if is_array else "boolean",
            element_java_type="boolean",
        )

    if isinstance(data_type, pydsdl.FloatType):
        if data_type.alignment_requirement != 1 or data_type.bit_length not in (16, 32, 64):
            raise ValueError(f"Unsupported float type: {dsdl_type.full_name}.{dsdl_name} ({data_type})")
        elem = "double" if data_type.bit_length == 64 else "float"
        return Field(
            name=java_name,
            dsdl_name=dsdl_name,
            bit_length=int(data_type.bit_length),
            skip_range_check=True,
            float_bits=int(data_type.bit_length),
            array_length=array_length,
            max_length=max_length,
            length_bit_length=length_bit_length,
            java_type=f"{elem}[]" if is_array else elem,
            element_java_type=elem,
        )

    if isinstance(data_type, (pydsdl.SignedIntegerType, pydsdl.UnsignedIntegerType)):
        if data_type.alignment_requirement != 1:
            raise ValueError(
                f"Only 1-bit-aligned integer fields are supported: "
                f"{dsdl_type.full_name}.{dsdl_name} ({data_type.alignment_requirement}-bit alignment)"
            )
        if data_type.bit_length < 1 or data_type.bit_length > 64:
            raise ValueError(
                f"Integer width out of bounds [1, 64]: {dsdl_type.full_name}.{dsdl_name} ({data_type.bit_length} bits)"
            )
        is_signed = isinstance(data_type, pydsdl.SignedIntegerType)
        skip_range = data_type.bit_length == 64
        return Field(
            name=java_name,
            dsdl_name=dsdl_name,
            bit_length=int(data_type.bit_length),
            signed=is_signed,
            minimum=None if skip_range else int(data_type.inclusive_value_range.min),
            maximum=None if skip_range else int(data_type.inclusive_value_range.max),
            skip_range_check=skip_range,
            array_length=array_length,
            max_length=max_length,
            length_bit_length=length_bit_length,
            java_type="long[]" if is_array else "long",
            element_java_type="long",
        )

    raise ValueError(f"Unsupported field data type: {dsdl_type.full_name}.{dsdl_name} ({data_type})")


def _describe_constant(
    dsdl_type: pydsdl.CompositeType,
    constant: pydsdl.Constant,
    reserved_static: frozenset[str],
    forbidden_names: set[str],
) -> Constant:
    java_name = mangle_identifier(constant.name, RESERVED_MEMBER_NAMES)
    if java_name in reserved_static or java_name in forbidden_names:
        raise ValueError(
            f"Constant name collides with class member in {dsdl_type.full_name}: "
            f"{constant.name!r} -> {java_name!r}"
        )
    data_type = constant.data_type
    if isinstance(data_type, pydsdl.BooleanType):
        if data_type.alignment_requirement != 1 or data_type.bit_length != 1:
            raise ValueError(f"Unsupported boolean constant layout in {dsdl_type.full_name}.{constant.name}")
        return Constant(
            name=java_name,
            dsdl_name=constant.name,
            java_type="boolean",
            java_literal="true" if bool(constant.value.native_value) else "false",
        )
    if isinstance(data_type, pydsdl.IntegerType):
        if data_type.alignment_requirement != 1 or data_type.bit_length < 1 or data_type.bit_length > 64:
            raise ValueError(
                f"Integer constant width out of [1, 64] bounds in {dsdl_type.full_name}.{constant.name}: "
                f"{data_type.bit_length}"
            )
        value = int(constant.value.native_value)
        if isinstance(data_type, pydsdl.UnsignedIntegerType) and value > 0x7FFFFFFFFFFFFFFF:
            literal = f"0x{value:016X}L"
        elif value == -9223372036854775808:
            literal = "-9223372036854775808L"
        else:
            literal = f"{value}L"
        return Constant(
            name=java_name,
            dsdl_name=constant.name,
            java_type="long",
            java_literal=literal,
        )
    if isinstance(data_type, pydsdl.FloatType):
        if data_type.alignment_requirement != 1 or data_type.bit_length not in (16, 32, 64):
            raise ValueError(f"Unsupported float constant type in {dsdl_type.full_name}.{constant.name}: {data_type}")
        raw_float = float(constant.value.native_value)
        if data_type.bit_length in (16, 32):
            try:
                f32 = struct.unpack("<f", struct.pack("<f", raw_float))[0]
            except OverflowError:
                f32 = math.copysign(math.inf, raw_float)
            if math.isnan(f32):
                literal = "Float.NaN"
            elif math.isinf(f32):
                literal = "Float.NEGATIVE_INFINITY" if f32 < 0 else "Float.POSITIVE_INFINITY"
            elif f32 == 0.0 and math.copysign(1.0, f32) < 0:
                literal = "-0.0f"
            elif f32 == 0.0:
                literal = "0.0f"
            else:
                literal = f"{f32!r}f"
            return Constant(
                name=java_name,
                dsdl_name=constant.name,
                java_type="float",
                java_literal=literal,
            )
        if math.isnan(raw_float):
            literal = "Double.NaN"
        elif math.isinf(raw_float):
            literal = "Double.NEGATIVE_INFINITY" if raw_float < 0 else "Double.POSITIVE_INFINITY"
        elif raw_float == 0.0 and math.copysign(1.0, raw_float) < 0:
            literal = "-0.0d"
        elif raw_float == 0.0:
            literal = "0.0d"
        else:
            literal = f"{raw_float!r}d"
        return Constant(
            name=java_name,
            dsdl_name=constant.name,
            java_type="double",
            java_literal=literal,
        )
    raise ValueError(f"Unsupported constant type in {dsdl_type.full_name}.{constant.name}: {data_type}")


def _composite_version_key(comp_type: pydsdl.CompositeType) -> str:
    actual = comp_type.inner_type if isinstance(comp_type, pydsdl.DelimitedType) else comp_type
    ver = actual.version
    return f"{actual.full_name}:{int(ver.major)}.{int(ver.minor)}"


def _describe_composite_meta(
    comp_type: pydsdl.CompositeType,
    parent_package: str,
    nested_types: dict[str, Type],
    version_anchors: Optional[dict[str, tuple[int, int]]] = None,
    version_naming: str = "stable",
) -> tuple[str, int, int, bool, bool, bool]:
    key = _composite_version_key(comp_type)
    nested = nested_types.get(key)
    if nested is None:
        nested = describe_type(
            comp_type,
            nested_types=nested_types,
            version_anchors=version_anchors,
            version_naming=version_naming,
        )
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
    return (
        _java_type_ref(parent_package, nested.package_name, nested.type_name),
        comp_min,
        comp_max,
        comp_var,
        nested.is_delimited,
        nested.has_variable_fields,
    )


def _describe_field(
    parent_type: pydsdl.CompositeType,
    parent_package: str,
    attribute: pydsdl.Field,
    nested_types: dict[str, Type],
    reserved_member_names: frozenset[str],
    version_anchors: Optional[dict[str, tuple[int, int]]] = None,
    version_naming: str = "stable",
) -> Field:
    if isinstance(attribute, pydsdl.PaddingField):
        void_type = attribute.data_type
        if not isinstance(void_type, pydsdl.VoidType) or void_type.alignment_requirement != 1:
            raise ValueError(f"Unsupported padding field in {parent_type.full_name}: {attribute}")
        return Field(
            name="",
            dsdl_name="",
            bit_length=int(void_type.bit_length),
            is_padding=True,
            java_type="void",
            element_java_type="void",
        )

    java_name = mangle_identifier(attribute.name, reserved_member_names)
    data_type = attribute.data_type

    if isinstance(data_type, pydsdl.FixedLengthArrayType):
        if data_type.capacity < 1 or data_type.capacity > 0x7FFFFFFF:
            raise ValueError(
                f"Fixed-length array capacity out of Java bounds: {parent_type.full_name}.{attribute.name} ({data_type.capacity})"
            )
        elem = data_type.element_type
        if isinstance(elem, pydsdl.CompositeType):
            if elem.alignment_requirement != 8:
                raise ValueError(f"Expected 8-bit composite element alignment in {parent_type.full_name}.{attribute.name}")
            ref, cmin, cmax, cvar, cdelim, chas_var = _describe_composite_meta(elem, parent_package, nested_types, version_anchors, version_naming)
            return Field(
                name=java_name,
                dsdl_name=attribute.name,
                bit_length=None,
                array_length=int(data_type.capacity),
                composite_java_type=ref,
                composite_min_size=cmin,
                composite_max_size=cmax,
                composite_variable_size=cvar,
                composite_is_delimited=cdelim,
                composite_has_serialized_size_method=chas_var,
                java_type=f"{ref}[]",
                element_java_type=ref,
            )
        if data_type.alignment_requirement != 1:
            raise ValueError(f"Unsupported non-composite array alignment: {parent_type.full_name}.{attribute.name}")
        return _describe_primitive_or_padding_field(
            parent_type, attribute.name, java_name, elem, array_length=int(data_type.capacity)
        )

    if isinstance(data_type, pydsdl.VariableLengthArrayType):
        if data_type.capacity < 1 or data_type.capacity > 0x7FFFFFFF:
            raise ValueError(
                f"Variable-length array capacity out of Java bounds: {parent_type.full_name}.{attribute.name} ({data_type.capacity})"
            )
        length_field = data_type.length_field_type
        if not isinstance(length_field, pydsdl.UnsignedIntegerType) or length_field.bit_length not in (8, 16, 32, 64):
            raise ValueError(
                f"Unsupported variable-length prefix type: {parent_type.full_name}.{attribute.name} ({length_field})"
            )
        elem = data_type.element_type
        if isinstance(elem, pydsdl.CompositeType):
            if elem.alignment_requirement != 8:
                raise ValueError(f"Expected 8-bit composite element alignment in {parent_type.full_name}.{attribute.name}")
            ref, cmin, cmax, cvar, cdelim, chas_var = _describe_composite_meta(elem, parent_package, nested_types, version_anchors, version_naming)
            return Field(
                name=java_name,
                dsdl_name=attribute.name,
                bit_length=None,
                max_length=int(data_type.capacity),
                length_bit_length=int(length_field.bit_length),
                composite_java_type=ref,
                composite_min_size=cmin,
                composite_max_size=cmax,
                composite_variable_size=cvar,
                composite_is_delimited=cdelim,
                composite_has_serialized_size_method=chas_var,
                java_type=f"{ref}[]",
                element_java_type=ref,
            )
        if data_type.alignment_requirement != 1:
            raise ValueError(f"Unsupported non-composite array alignment: {parent_type.full_name}.{attribute.name}")
        return _describe_primitive_or_padding_field(
            parent_type,
            attribute.name,
            java_name,
            elem,
            max_length=int(data_type.capacity),
            length_bit_length=int(length_field.bit_length),
        )

    if isinstance(data_type, pydsdl.CompositeType):
        if data_type.alignment_requirement != 8:
            raise ValueError(f"Only 8-bit-aligned composite fields are supported: {parent_type.full_name}.{attribute.name}")
        ref, cmin, cmax, cvar, cdelim, chas_var = _describe_composite_meta(data_type, parent_package, nested_types, version_anchors, version_naming)
        return Field(
            name=java_name,
            dsdl_name=attribute.name,
            bit_length=None,
            composite_java_type=ref,
            composite_min_size=cmin,
            composite_max_size=cmax,
            composite_variable_size=cvar,
            composite_is_delimited=cdelim,
            composite_has_serialized_size_method=chas_var,
            java_type=ref,
            element_java_type=ref,
        )

    return _describe_primitive_or_padding_field(parent_type, attribute.name, java_name, data_type)


def _compute_bit_bounds(fields: list[Field]) -> tuple[int, int]:
    min_bits = 0
    max_bits = 0
    for field in fields:
        if field.composite_java_type is not None:
            min_bits = ((min_bits + 7) // 8) * 8
            max_bits = ((max_bits + 7) // 8) * 8
            if field.array_length is not None:
                min_bits += field.array_length * field.composite_min_size * 8
                max_bits += field.array_length * field.composite_max_size * 8
            elif field.max_length is not None:
                min_bits += field.length_bit_length
                max_bits += field.length_bit_length + field.max_length * field.composite_max_size * 8
            else:
                min_bits += field.composite_min_size * 8
                max_bits += field.composite_max_size * 8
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
            if field.array_length is not None:
                variant_min = aligned_tag + field.array_length * field.composite_min_size * 8
                variant_max = aligned_tag + field.array_length * field.composite_max_size * 8
            elif field.max_length is not None:
                variant_min = aligned_tag + field.length_bit_length
                variant_max = aligned_tag + field.length_bit_length + field.max_length * field.composite_max_size * 8
            else:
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
    version_anchors: Optional[dict[str, tuple[int, int]]] = None,
    version_naming: str = "stable",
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
            version_anchors=version_anchors,
            version_naming=version_naming,
        )
        return replace(inner, is_delimited=True, extent_bytes=extent_bytes)

    is_union = isinstance(dsdl_type, pydsdl.UnionType)
    if not isinstance(dsdl_type, (pydsdl.StructureType, pydsdl.UnionType)):
        raise ValueError(f"Unsupported composite type: {dsdl_type.full_name}")

    default_package, default_name = _composite_name_parts(dsdl_type, version_anchors, version_naming)
    package_name = package_override if package_override is not None else default_package
    type_name = name_override if name_override is not None else default_name
    reserved = UNION_RESERVED_MEMBER_NAMES if is_union else RESERVED_MEMBER_NAMES
    reserved_static = UNION_STATIC_MEMBER_NAMES if is_union else STATIC_MEMBER_NAMES

    raw_fields: list[Field] = []
    raw_constants: list[Constant] = []
    seen_field_names: set[str] = set()
    seen_constant_names: set[str] = set()
    for attribute in dsdl_type.attributes:
        if isinstance(attribute, pydsdl.Field):
            if is_union and isinstance(attribute, pydsdl.PaddingField):
                raise ValueError(f"Padding fields are not supported inside unions: {dsdl_type.full_name}")
            described = _describe_field(
                dsdl_type, package_name, attribute, cache, reserved, version_anchors, version_naming
            )
            if not described.is_padding:
                if described.name in seen_field_names or described.name in seen_constant_names:
                    raise ValueError(
                        f"Field names collide after Java identifier mangling in {dsdl_type.full_name}: "
                        f"{attribute.name!r} -> {described.name!r}"
                    )
                seen_field_names.add(described.name)
            raw_fields.append(described)
        elif isinstance(attribute, pydsdl.Constant):
            const_desc = _describe_constant(
                dsdl_type, attribute, reserved_static, seen_field_names | seen_constant_names
            )
            seen_constant_names.add(const_desc.name)
            raw_constants.append(const_desc)
        else:
            raise ValueError(f"Unsupported DSDL attribute in {dsdl_type.full_name}: {attribute!r}")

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
            pascal_name = _to_pascal_case(field.name)
            enum_name = _to_enum_name(field.name)
            if not JAVA_IDENTIFIER.fullmatch(pascal_name) or pascal_name in seen_pascal or enum_name in seen_enum:
                raise ValueError(f"Union field names map ambiguously in {dsdl_type.full_name}: {field.dsdl_name!r}")
            seen_pascal.add(pascal_name)
            seen_enum.add(enum_name)
            fields.append(replace(field, pascal_name=pascal_name, enum_name=enum_name))
        min_bits, max_bits = _compute_union_bit_bounds(tag_bit_length, fields)
    else:
        fields = raw_fields
        min_bits, max_bits = _compute_bit_bounds(fields)

    if max_bits > 0x7FFFFFFF:
        raise ValueError(f"Maximum bit length exceeds Java int offset bounds for {dsdl_type.full_name}: {max_bits}")

    min_serialized_size = (min_bits + 7) // 8
    max_serialized_size = (max_bits + 7) // 8
    has_aligned_fields = any(field.composite_java_type is not None for field in fields)
    has_variable_fields = (
        min_serialized_size != max_serialized_size
        or any(field.max_length is not None or field.composite_variable_size for field in fields)
    )
    fixed_bit_length = (
        0
        if (is_union or has_aligned_fields)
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
        has_aligned_fields=has_aligned_fields,
        fixed_bit_length=fixed_bit_length,
        fields=tuple(fields),
        constants=tuple(raw_constants),
        is_union=is_union,
        tag_bit_length=tag_bit_length,
    )


def describe_service(
    dsdl_type: pydsdl.ServiceType,
    nested_types: Optional[dict[str, Type]] = None,
    version_anchors: Optional[dict[str, tuple[int, int]]] = None,
    version_naming: str = "stable",
) -> tuple[Type, Type]:
    cache = nested_types if nested_types is not None else {}
    package_name, base_name = _composite_name_parts(dsdl_type, version_anchors, version_naming)
    request_type = describe_type(
        dsdl_type.request_type,
        nested_types=cache,
        package_override=package_name,
        name_override=f"{base_name}Request",
        version_anchors=version_anchors,
        version_naming=version_naming,
    )
    response_type = describe_type(
        dsdl_type.response_type,
        nested_types=cache,
        package_override=package_name,
        name_override=f"{base_name}Response",
        version_anchors=version_anchors,
        version_naming=version_naming,
    )
    return request_type, response_type


def _collect_version_anchors(items: list[pydsdl.CompositeType]) -> dict[str, tuple[int, int]]:
    versions_by_name: dict[str, set[tuple[int, int]]] = {}
    visited: set[str] = set()

    def visit_composite(comp: pydsdl.CompositeType) -> None:
        if isinstance(comp, pydsdl.ServiceType):
            ver = comp.version
            versions_by_name.setdefault(comp.full_name, set()).add((int(ver.major), int(ver.minor)))
            visit_composite(comp.request_type)
            visit_composite(comp.response_type)
            return
        actual = comp.inner_type if isinstance(comp, pydsdl.DelimitedType) else comp
        key = _composite_version_key(actual)
        if key in visited:
            return
        visited.add(key)
        ver = actual.version
        versions_by_name.setdefault(actual.full_name, set()).add((int(ver.major), int(ver.minor)))
        if hasattr(actual, "attributes"):
            for attr in actual.attributes:
                if not isinstance(attr, pydsdl.Field):
                    continue
                dt = attr.data_type
                if isinstance(dt, (pydsdl.FixedLengthArrayType, pydsdl.VariableLengthArrayType)):
                    dt = dt.element_type
                if isinstance(dt, pydsdl.CompositeType):
                    visit_composite(dt)

    for item in items:
        visit_composite(item)
    return {name: min(vers) for name, vers in versions_by_name.items()}


def load_types(
    dsdl_roots: list[Path],
    lookup_dirs: Optional[list[Path]] = None,
    version_naming: str = "stable",
) -> list[Type]:
    if version_naming not in VERSION_NAMING_POLICIES:
        raise ValueError(f"Unsupported version_naming policy {version_naming!r}; expected one of {VERSION_NAMING_POLICIES}")
    nested_types: dict[str, Type] = {}
    result: list[Type] = []
    ns_dirs = sorted(
        (p for root in dsdl_roots for p in root.iterdir() if p.is_dir()),
        key=lambda p: (p.name, str(p.resolve())),
    )
    extra_lookups = list(lookup_dirs or ())
    parsed_all: list[pydsdl.CompositeType] = []
    for ns_dir in ns_dirs:
        peer_lookups = [d for d in (ns_dirs + extra_lookups) if d.resolve() != ns_dir.resolve()]
        parsed_all.extend(pydsdl.read_namespace(ns_dir, lookup_directories=[str(d) for d in peer_lookups]))

    seen_type_versions: set[tuple[str, int, int]] = set()
    for item in parsed_all:
        ver_key = (item.full_name, int(item.version.major), int(item.version.minor))
        if ver_key in seen_type_versions:
            raise ValueError(
                f"Duplicate DSDL definition for {item.full_name}.{ver_key[1]}.{ver_key[2]} across input roots"
            )
        seen_type_versions.add(ver_key)

    parsed_sorted = sorted(
        parsed_all,
        key=lambda item: (item.full_name, int(item.version.major), int(item.version.minor)),
    )
    version_anchors = _collect_version_anchors(parsed_sorted)
    for item in parsed_sorted:
        if isinstance(item, pydsdl.ServiceType):
            req, res = describe_service(
                item,
                nested_types=nested_types,
                version_anchors=version_anchors,
                version_naming=version_naming,
            )
            result.extend((req, res))
        else:
            result.append(
                describe_type(
                    item,
                    nested_types=nested_types,
                    version_anchors=version_anchors,
                    version_naming=version_naming,
                )
            )
    names = [(item.package_name, item.type_name) for item in result]
    if len(names) != len(set(names)):
        raise ValueError("Multiple DSDL types map to the same Java class name")
    return result


def generate(
    dsdl_roots: Path | list[Path],
    output_dir: Path = DEFAULT_OUTPUT,
    lookup_dirs: Optional[list[Path]] = None,
    version_naming: str = "stable",
) -> list[Path]:
    roots = [dsdl_roots] if isinstance(dsdl_roots, Path) else list(dsdl_roots)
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
    for dsdl_type in load_types(roots, lookup_dirs=lookup_dirs, version_naming=version_naming):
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
    parser.add_argument("--dsdl", type=Path, action="append", required=True, help="Root directory containing namespace subdirectories")
    parser.add_argument("--lookup", type=Path, action="append", default=[], help="Additional DSDL lookup root")
    parser.add_argument("--out", type=Path, default=DEFAULT_OUTPUT)
    parser.add_argument(
        "--version-naming",
        choices=VERSION_NAMING_POLICIES,
        default="stable",
        help="stable keeps the lowest version unversioned (<Name>) and suffixes additional versions (<Name>_<M>_<m>); versioned suffixes all versions",
    )
    arguments = parser.parse_args()
    for path in generate(
        arguments.dsdl,
        arguments.out,
        lookup_dirs=arguments.lookup,
        version_naming=arguments.version_naming,
    ):
        print(path)


if __name__ == "__main__":
    main()
