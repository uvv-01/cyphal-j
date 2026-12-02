"""Probe Nunavut 3.1.1 target loading/public hooks. Author: Yuvraj Singh."""

from __future__ import annotations

import argparse
from pathlib import Path
from tempfile import TemporaryDirectory

from jinja2 import Environment, FileSystemLoader, StrictUndefined
from nunavut import (
    AbstractGenerator,
    LanguageConfig,
    Namespace,
    ResourceType,
    generate_all_from_namespace_with_generators,
)
from nunavut.lang import Language, LanguageClassLoader, LanguageContext, LanguageContextBuilder

ROOT = Path(__file__).resolve().parents[1]


class JavaLanguage(Language):
    """Small Java language descriptor built through Nunavut's public base class."""

    def get_includes(self, dep_types):
        return []


class JavaProbeGenerator(AbstractGenerator):
    def __init__(self, namespace, resource_types, template_path: Path):
        super().__init__(namespace, resource_types)
        self.template_path = template_path
        self.environment = Environment(
            loader=FileSystemLoader(template_path.parent),
            undefined=StrictUndefined,
            autoescape=False,
        )

    def get_templates(self):
        return [self.template_path]

    def generate_all(self, is_dryrun=False, allow_overwrite=True):
        template = self.environment.get_template(self.template_path.name)
        outputs = []
        for dsdl_type, _ in self.namespace.get_all_datatypes():
            output = self.namespace.find_output_path_for_type(dsdl_type)
            output.parent.mkdir(parents=True, exist_ok=True)
            if output.exists() and not allow_overwrite:
                raise FileExistsError(output)
            if not is_dryrun:
                source = template.render(
                    namespace_name=dsdl_type.full_namespace,
                    type_name=dsdl_type.short_name,
                )
                output.write_text(source, encoding="utf-8", newline="\n")
            outputs.append(output)
        return outputs


class NoSupportGenerator(AbstractGenerator):
    def get_templates(self):
        return []

    def generate_all(self, is_dryrun=False, allow_overwrite=True):
        return []


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()

    builder = LanguageContextBuilder()
    print("Built-in target languages:", ", ".join(builder.get_supported_language_names()))
    try:
        builder.set_target_language("java").create()
    except Exception as error:  # The result is reported so this experiment remains informative.
        print(f"LanguageContextBuilder Java target: {type(error).__name__}: {error}")
    try:
        LanguageClassLoader().load_language_class("java")
    except Exception as error:
        print(f"LanguageClassLoader Java target: {type(error).__name__}: {error}")

    output_context = TemporaryDirectory() if args.out is None else None
    output_dir = args.out or Path(output_context.name)
    try:
        config = LanguageConfig()
        config.add_section("nunavut.lang.java")
        config.set("nunavut.lang.java", Language.WKCV_DEFINITION_FILE_EXTENSION, ".java")
        java_language = JavaLanguage("nunavut.lang.java", config)
        language_context = LanguageContext(config, java_language, lambda: {"java": java_language})
        index = Namespace.read_namespace(output_dir, language_context, ROOT / "dsdl" / "poc")

        generator = JavaProbeGenerator(
            index,
            ResourceType.ANY.value,
            ROOT / "templates" / "nunavut_probe.java.j2",
        )
        support = NoSupportGenerator(index, ResourceType.ONLY.value)
        result = generate_all_from_namespace_with_generators(index, generator, support)
        print("Public Nunavut generator hook outputs:")
        for path in result.generated_files:
            print(path)
        expected_count = len(list((ROOT / "dsdl" / "poc").glob("*.dsdl")))
        if len(result.generated_files) != expected_count:
            raise RuntimeError(f"Expected {expected_count} generated probe files, got {len(result.generated_files)}")
    finally:
        if output_context is not None:
            output_context.cleanup()


if __name__ == "__main__":
    main()
