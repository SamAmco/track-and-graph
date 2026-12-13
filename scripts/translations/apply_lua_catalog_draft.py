#!/usr/bin/env python3
"""Apply a complete, validated Lua translation draft to source files."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from languages import ALL_LANGUAGES
from lua_catalog import LuaTranslationError, source_manifest, validate_values
from lua_translation_sources import LUA_ROOT, source_adapter


def prepare_draft_updates(payload: dict, locales: list[str]) -> dict[Path, str]:
    """Resolve destinations through a source adapter and prepare every edit before writing."""
    source = payload.get("source")
    if not isinstance(source, dict):
        raise LuaTranslationError("draft has no English source snapshot; generate a new draft")
    kind, selector = source.get("kind"), source.get("selector")
    if selector is not None and not isinstance(selector, str):
        raise LuaTranslationError("source selector must be a string")
    adapter = source_adapter(kind)
    translations = payload.get("translations")
    if not isinstance(translations, dict):
        raise LuaTranslationError("draft has no translations object")
    expected_targets = set(locales) - {"en"}
    if set(translations) != expected_targets:
        raise LuaTranslationError("draft must contain every target locale exactly once")
    if not all(isinstance(values, dict) for values in translations.values()):
        raise LuaTranslationError("locale translations must be keyed objects")
    identifiers = set().union(*(set(values) for values in translations.values()))
    fields = adapter.fields_for_apply(identifiers, selector)
    if not fields:
        raise LuaTranslationError("draft contains no known source fields")
    expected_ids = {field.id for field in fields}
    for locale, values in translations.items():
        if set(values) != expected_ids:
            raise LuaTranslationError(f"{locale} field set does not match the selected complete source")
        validate_values(fields, values)
    if source != source_manifest(kind, selector, fields):
        raise LuaTranslationError("English source changed since this draft was generated; generate a new draft")
    return adapter.prepare_updates(fields, translations, locales, selector)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("draft", type=Path)
    args = parser.parse_args()
    payload = json.loads(args.draft.read_text(encoding="utf-8"))
    locales = [language.locale for language in ALL_LANGUAGES]
    for path, updated in prepare_draft_updates(payload, locales).items():
        path.write_text(updated, encoding="utf-8")
        print(f"Updated {path.relative_to(LUA_ROOT.parent)}")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (LuaTranslationError, ValueError, json.JSONDecodeError) as error:
        print(f"error: {error}", file=sys.stderr)
        raise SystemExit(1) from error
