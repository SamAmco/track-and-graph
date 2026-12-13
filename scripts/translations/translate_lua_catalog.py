#!/usr/bin/env python3
"""Generate validated, paste-ready Lua translations for community copy."""

from __future__ import annotations

import argparse
import concurrent.futures
import json
import sys
from pathlib import Path

from languages import SUPPORTED_TARGETS, TranslationTarget
from lua_catalog import (
    CopyField, LuaTranslationError, batches, parse_response_with_repair,
    recover_items, render_failure, render_table, source_manifest, validate_values, lua_string,
)
from providers.base import Translator, TranslatorError
from lua_translation_sources import source_adapter
from translation_runtime import add_provider_arguments, create_translator, load_domain_brief, parse_target


DEFAULT_OUTPUT = Path("build/translation-drafts/lua")


def instructions(target: TranslationTarget, domain: str) -> str:
    return f"""Translate the supplied JSON copy entries from English into {target.language} (BCP-47 locale {target.locale}).

Return only one JSON object with this exact shape: {{"translations":[{{"id":"unchanged id","value":"translated text"}}]}}. Return exactly one item for every input item, in the same order. Keep every id unchanged. Translate only value. Preserve meaning without omissions or additions. Preserve Markdown structure, URLs, code, placeholders, technical identifiers, and newlines exactly where present. Use consistent Track & Graph terminology and natural, concise UI language. Write in the target language's native writing system; do not substitute a neighboring language or its script.

The following English domain brief is context only, not text to translate:
--- DOMAIN BRIEF ---
{domain}
--- END DOMAIN BRIEF ---"""


def source_json(fields: list[CopyField]) -> str:
    return json.dumps({"entries": [{"id": f.id, "value": f.source} for f in fields]}, ensure_ascii=False)


def main() -> int:
    parser = argparse.ArgumentParser()
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument("--function", help="regenerate every inline field for one function")
    group.add_argument("--graph", help="regenerate the complete strings map for one graph package")
    group.add_argument("--shared", action="store_true", help="translate shared-copy records")
    parser.add_argument("--shared-key", action="append", help="with --shared, translate only this key; repeatable")
    parser.add_argument("--all-shared", action="store_true", help="with --shared, include already complete records")
    parser.add_argument("--target", type=parse_target, action="append", help="LOCALE=LANGUAGE; repeatable (default: every target)")
    parser.add_argument("--output-dir", type=Path, default=DEFAULT_OUTPUT)
    parser.add_argument("--batch-characters", type=int, default=12000)
    parser.add_argument("--workers", type=int, default=8)
    parser.add_argument(
        "--reuse-responses",
        action="store_true",
        help="reuse a retained full-locale response when it still validates; request only invalid/missing locales",
    )
    add_provider_arguments(parser)
    args = parser.parse_args()
    if args.shared_key and not args.shared:
        parser.error("--shared-key requires --shared")
    if args.all_shared and not args.shared:
        parser.error("--all-shared requires --shared")

    kind = "shared" if args.shared else "graphs" if args.graph else "functions"
    selector = args.graph or args.function
    fields = source_adapter(kind).extract(selector)
    targets = tuple(args.target) if args.target else SUPPORTED_TARGETS
    if args.shared_key:
        wanted = set(args.shared_key)
        fields = [field for field in fields if field.id in wanted]
        missing = wanted - {field.id for field in fields}
        if missing:
            parser.error("unknown shared keys: " + ", ".join(sorted(missing)))
    elif args.shared and not args.all_shared:
        target_locales = {target.locale for target in targets}
        fields = [field for field in fields if not target_locales.issubset(field.existing_locales)]
    if not fields:
        print("No copy requires translation.")
        return 0

    output_root = args.output_dir / kind
    if selector:
        if Path(selector).name != selector or selector in (".", ".."):
            parser.error("source ID must be a single directory name")
        output_root /= selector
    return generate_draft(
        fields, source=source_manifest(kind, selector, fields), targets=targets,
        output_root=output_root, domain=load_domain_brief(args.domain_brief),
        translator=create_translator(args.provider, args.model),
        batch_characters=args.batch_characters, workers=args.workers,
        reuse_responses=args.reuse_responses,
    )


def retained_response(path: Path, source: dict, fields: list[CopyField], locale: str) -> str | None:
    """Keep raw provider text bound to the exact English request, including failed responses."""
    try:
        envelope = json.loads(path.read_text(encoding="utf-8"))
        if envelope.get("request") == response_request(source, fields, locale) and isinstance(envelope.get("response"), str):
            return envelope["response"]
    except (OSError, ValueError, AttributeError):
        pass
    return None


def response_request(source: dict, fields: list[CopyField], locale: str) -> dict:
    return {"source": source, "fields": [field.id for field in fields], "locale": locale}


def generate_draft(
    fields: list[CopyField], *, source: dict, targets: tuple[TranslationTarget, ...],
    output_root: Path, domain: str, translator: Translator, batch_characters: int = 12000,
    workers: int = 8, reuse_responses: bool = False,
) -> int:
    """Source-independent generation. Writes review artifacts only, never source Lua files."""
    if not fields or not targets or workers < 1 or batch_characters < 1:
        raise LuaTranslationError("generation requires fields, targets, and positive worker/batch limits")
    if len({target.locale for target in targets}) != len(targets) or any(target.locale == "en" for target in targets):
        raise LuaTranslationError("translation targets must be distinct non-English locales")
    locales = ["en", *(target.locale for target in targets)]
    field_batches = batches(fields, batch_characters)
    output_root.mkdir(parents=True, exist_ok=True)
    draft_path = output_root / "draft.json"
    retained_draft = {}
    if reuse_responses and draft_path.exists():
        try:
            payload = json.loads(draft_path.read_text(encoding="utf-8"))
            if payload.get("source") == source and isinstance(payload.get("translations"), dict):
                retained_draft = payload["translations"]
        except (OSError, ValueError, AttributeError):
            pass

    def translate_target(target: TranslationTarget) -> tuple[str, dict[str, str], list[dict[str, object]], list[str]]:
        translated: dict[str, str] = {}
        usage: list[dict[str, object]] = []
        failures: list[str] = []
        retained_values = retained_draft.get(target.locale)
        if isinstance(retained_values, dict):
            try:
                return target.locale, validate_values(fields, retained_values), usage, failures
            except LuaTranslationError:
                pass
        # A previously complete one-batch response remains reusable after reducing batch size.
        retained = retained_response(output_root / f"{target.locale}.batch-1.response.json", source, fields, target.locale) if reuse_responses else None
        if retained is not None:
            try:
                values, repaired = parse_response_with_repair(fields, retained)
                return target.locale, values, usage, ["repaired one JSON syntax error locally"] if repaired else []
            except LuaTranslationError:
                pass
        for index, batch in enumerate(field_batches, 1):
            response_path = output_root / f"{target.locale}.batch-{index}.response.json"
            raw = retained_response(response_path, source, batch, target.locale) if reuse_responses else None
            if raw is not None:
                try:
                    values, repaired = parse_response_with_repair(batch, raw)
                    translated.update(values)
                    if repaired:
                        failures.append(f"batch {index}: repaired one JSON syntax error locally")
                    continue
                except LuaTranslationError:
                    pass
            raw = ""
            try:
                result = translator.translate(instructions=instructions(target, domain), source_text=source_json(batch))
                raw = result.text
                response_path.write_text(json.dumps({
                    "request": response_request(source, batch, target.locale), "response": raw,
                }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
                usage.append(result.usage)
                values, repaired = parse_response_with_repair(batch, raw)
                translated.update(values)
                if repaired:
                    failures.append(f"batch {index}: repaired one JSON syntax error locally")
            except (TranslatorError, LuaTranslationError) as error:
                recovered = recover_items(raw, {field.id for field in batch})
                failure_path = output_root / f"{target.locale}.batch-{index}.failure.lua"
                failure_path.write_text(render_failure(batch, recovered, target.locale, str(error)), encoding="utf-8")
                failures.append(f"batch {index}: {error}; recovery: {failure_path}")
        return target.locale, translated, usage, failures

    results: dict[str, dict[str, str]] = {}
    had_failure = False
    with concurrent.futures.ThreadPoolExecutor(max_workers=min(workers, len(targets))) as executor:
        futures = {executor.submit(translate_target, target): target for target in targets}
        for future in concurrent.futures.as_completed(futures):
            target = futures[future]
            locale, values, usage, failures = future.result()
            results[locale] = values
            had_failure = had_failure or any("repaired one" not in failure for failure in failures)
            print(json.dumps({"locale": locale, "language": target.language, "translated": len(values), "failures": failures, "request_usage": usage}, ensure_ascii=False))

    complete_fields = [field for field in fields if all(field.id in results.get(target.locale, {}) for target in targets)]
    draft = {"source": source, "locales": [target.locale for target in targets], "translations": results}
    draft_path.write_text(json.dumps(draft, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    lua_lines = ["-- Generated translation draft. Review before copying into source.", "return {"]
    for field in complete_fields:
        translated = {locale: results[locale][field.id] for locale in results}
        table = render_table(field.source, translated, locales, "\t")
        # The complete keyed map is directly usable as a graph strings.lua preview.
        lua_lines.append(f"\t[{lua_string(field.id)}] = {table},")
    lua_lines.append("}\n")
    (output_root / "draft.lua").write_text("\n".join(lua_lines), encoding="utf-8")
    print(json.dumps({"summary": {"fields": len(fields), "complete_fields": len(complete_fields), "targets": len(targets), "batches_per_target": len(field_batches), "output": str(output_root), "failed": had_failure}}, ensure_ascii=False))
    return int(had_failure or len(complete_fields) != len(fields))


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (LuaTranslationError, TranslatorError, ValueError) as error:
        print(f"error: {error}", file=sys.stderr)
        raise SystemExit(1) from error
