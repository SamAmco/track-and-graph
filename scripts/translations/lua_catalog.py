"""Source-independent Lua translation fields, response validation, and draft rendering."""

from __future__ import annotations

import json
import re
from dataclasses import dataclass
from typing import Iterable

from markdown_validation import validate_markdown


class LuaTranslationError(ValueError):
    pass


@dataclass(frozen=True)
class CopyField:
    id: str
    source: str
    markdown: bool
    existing_locales: frozenset[str] = frozenset()
    lua_format: bool = False


def source_manifest(kind: str, selector: str | None, fields: Iterable[CopyField]) -> dict:
    """An English snapshot carried by drafts, not persistent incremental translation state."""
    return {"kind": kind, "selector": selector, "fields": {
        field.id: {"english": field.source, "markdown": field.markdown, "lua_format": field.lua_format}
        for field in fields
    }}


def lua_format_tokens(text: str, identifier: str) -> list[str]:
    # The Lua exporter checks each English token with string.format. Account for
    # every '%' here, including malformed additions between otherwise valid tokens.
    tokens = re.findall(r"%%|%[-+ #0]*[0-9]*(?:\.[0-9]*)?[cdiouxXaAeEfgGqs]|%", text)
    if "%" in tokens:
        raise LuaTranslationError(f"invalid Lua format for {identifier}")
    return tokens


def validate_values(fields: Iterable[CopyField], values: dict[str, str]) -> dict[str, str]:
    return parse_response(fields, json.dumps({"translations": [
        {"id": key, "value": value} for key, value in values.items()
    ]}, ensure_ascii=False))


def parse_response(fields: Iterable[CopyField], response_text: str) -> dict[str, str]:
    expected = {field.id: field for field in fields}
    try:
        payload = json.loads(response_text)
    except json.JSONDecodeError as error:
        raise LuaTranslationError(f"response is not valid JSON: {error}") from error
    if not isinstance(payload, dict) or set(payload) != {"translations"}:
        raise LuaTranslationError("response must contain only a 'translations' array")
    if not isinstance(payload["translations"], list):
        raise LuaTranslationError("'translations' must be an array")
    parsed: dict[str, str] = {}
    for item in payload["translations"]:
        if not isinstance(item, dict) or set(item) != {"id", "value"}:
            raise LuaTranslationError("each translation must contain only 'id' and 'value'")
        identifier, value = item["id"], item["value"]
        if not isinstance(identifier, str) or identifier not in expected:
            raise LuaTranslationError(f"unexpected translation id: {identifier!r}")
        if identifier in parsed:
            raise LuaTranslationError(f"duplicate translation id: {identifier}")
        if not isinstance(value, str) or not value.strip():
            raise LuaTranslationError(f"translation {identifier} must be a non-empty string")
        if expected[identifier].lua_format and lua_format_tokens(value, identifier) != lua_format_tokens(
            expected[identifier].source, identifier
        ):
            raise LuaTranslationError(f"translation {identifier} changed Lua format placeholders")
        if expected[identifier].markdown:
            failures = validate_markdown(expected[identifier].source, value).failures
            if failures:
                raise LuaTranslationError(f"translation {identifier} changed Markdown: {', '.join(failures)}")
        parsed[identifier] = value
    missing = sorted(expected.keys() - parsed.keys())
    if missing:
        raise LuaTranslationError("response omitted translation ids: " + ", ".join(missing))
    return parsed


def parse_response_with_repair(
    fields: Iterable[CopyField], response_text: str
) -> tuple[dict[str, str], bool]:
    fields = tuple(fields)
    original_error: LuaTranslationError | None = None
    try:
        return parse_response(fields, response_text), False
    except LuaTranslationError as error:
        original_error = error
        try:
            json.loads(response_text)
        except json.JSONDecodeError as json_error:
            positions = range(max(0, json_error.pos - 2), min(len(response_text), json_error.pos + 2) + 1)
        else:
            raise original_error
    candidates: dict[str, dict[str, str]] = {}
    for position in positions:
        variants = [response_text[:position] + c + response_text[position:] for c in ('}', ']', ',', '"', ':')]
        if position < len(response_text):
            variants.append(response_text[:position] + response_text[position + 1:])
        for candidate in variants:
            try:
                values = parse_response(fields, candidate)
            except LuaTranslationError:
                continue
            candidates[json.dumps(values, ensure_ascii=False, sort_keys=True)] = values
    if len(candidates) != 1:
        raise LuaTranslationError("automatic JSON repair did not find exactly one fully validated result") from original_error
    return next(iter(candidates.values())), True


def batches(fields: Iterable[CopyField], max_characters: int) -> list[list[CopyField]]:
    result: list[list[CopyField]] = []
    current: list[CopyField] = []
    size = 0
    for field in fields:
        field_size = len(field.id) + len(field.source) + 80
        if current and size + field_size > max_characters:
            result.append(current)
            current, size = [], 0
        current.append(field)
        size += field_size
    if current:
        result.append(current)
    return result


def lua_string(value: str, indent: str = "") -> str:
    if "\n" not in value or "\r" in value:
        escapes = {'"': '\\"', "\\": "\\\\", "\n": "\\n", "\r": "\\r", "\t": "\\t"}
        return '"' + "".join(
            escapes.get(char, f"\\{ord(char):03d}" if ord(char) < 32 else char) for char in value
        ) + '"'
    equals = ""
    while f"]{equals}]" in value:
        equals += "="
    return f"[{equals}[\n{value}]{equals}]"


def render_table(source: str, translations: dict[str, str], locales: Iterable[str], indent: str,
                 *, markdown: bool = False, lua_format: bool = False) -> str:
    lines = ["{"]
    if markdown:
        lines.append(f"{indent}\tmarkdown = true,")
    if lua_format:
        lines.append(f"{indent}\tlua_format = true,")
    values = {"en": source, **translations}
    for locale in locales:
        value = values[locale]
        rendered = lua_string(value, indent + "\t")
        lines.append(f'{indent}\t["{locale}"] = {rendered},')
    lines.append(indent + "}")
    return "\n".join(lines)


def render_strings_map(fields: Iterable[CopyField], translations: dict[str, dict[str, str]],
                       locales: list[str], *, include_flags: bool) -> str:
    lines = ["return {"]
    for field in fields:
        values = {locale: translations[locale][field.id] for locale in locales if locale != "en"}
        table = render_table(field.source, values, locales, "\t",
                             markdown=include_flags and field.markdown,
                             lua_format=include_flags and field.lua_format)
        lines.append(f"\t[{lua_string(field.id)}] = {table},")
    lines.append("}\n")
    return "\n".join(lines)


def render_failure(fields: Iterable[CopyField], recovered: dict[str, str], locale: str, error: str) -> str:
    lines = [f"-- Translation failure for {locale}: {error}", "-- Repair the FIXME values, then use this file as a recovery reference.", "return {"]
    for field in fields:
        value = recovered.get(field.id, field.source)
        marker = "" if field.id in recovered else " -- FIXME: provider value missing or invalid"
        rendered = lua_string(value, "\t")
        lines.append(f"\t[{json.dumps(field.id)}] = {rendered},{marker}")
    lines.append("}\n")
    return "\n".join(lines)


def recover_items(response_text: str, expected_ids: set[str]) -> dict[str, str]:
    recovered: dict[str, str] = {}
    decoder = json.JSONDecoder()
    for match in re.finditer(r'\{\s*"id"\s*:', response_text):
        try:
            item, _ = decoder.raw_decode(response_text, match.start())
        except json.JSONDecodeError:
            continue
        if isinstance(item, dict) and set(item) == {"id", "value"} and item["id"] in expected_ids and isinstance(item["value"], str):
            recovered[item["id"]] = item["value"]
    return recovered
