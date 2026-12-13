"""Source adapters for Lua copy. Translation/provider code must not know Lua source layouts.

Adapters extract keyed English fields and prepare source-file updates. Paths are resolved
from the current repository, never accepted from translation drafts.
"""

from __future__ import annotations

import json
import re
import subprocess
from pathlib import Path
from typing import Protocol

from lua_catalog import CopyField, LuaTranslationError, render_table, lua_string, lua_format_tokens

REPO_ROOT = Path(__file__).resolve().parents[2]
LUA_ROOT = REPO_ROOT / "lua"


def _export(kind: str, selector: str | None = None, root: Path | None = None) -> dict:
    command = ["lua", "tools/export-translatable-copy.lua", kind]
    if selector:
        command.append(selector)
    if root is not None:
        command.append(str(root))
    result = subprocess.run(command, cwd=LUA_ROOT, text=True, capture_output=True, check=False)
    if result.returncode:
        raise LuaTranslationError(result.stderr.strip() or result.stdout.strip())
    return json.loads(result.stdout)


class SourceAdapter(Protocol):
    def extract(self, selector: str | None = None) -> list[CopyField]: ...

    def fields_for_apply(self, identifiers: set[str], selector: str | None) -> list[CopyField]: ...

    def prepare_updates(
        self, fields: list[CopyField], translations: dict[str, dict[str, str]], locales: list[str],
        selector: str | None = None,
    ) -> dict[Path, str]: ...


class FunctionSource:
    def extract(self, selector: str | None = None) -> list[CopyField]:
        return [
            CopyField(f'{item["id"]}/{field["id"]}', field["source"], bool(field["markdown"]))
            for item in _export("functions", selector)["items"]
            for field in item["fields"]
        ]

    def fields_for_apply(self, identifiers: set[str], selector: str | None) -> list[CopyField]:
        selected = {identifier.split("/", 1)[0] for identifier in identifiers}
        return [field for field in self.extract(selector) if field.id.split("/", 1)[0] in selected]

    def prepare_updates(self, fields, translations, locales, selector=None) -> dict[Path, str]:
        updates = {}
        selected = {field.id.split("/", 1)[0] for field in fields}
        for identifier in sorted(selected):
            item = _export("functions", identifier)["items"][0]
            path = LUA_ROOT / item["path"]
            own_fields = [field for field in fields if field.id.split("/", 1)[0] == identifier]
            updates[path] = apply_function_translations(path.read_text(encoding="utf-8"), own_fields, translations, locales)
        return updates


class SharedSource:
    def extract(self, selector: str | None = None) -> list[CopyField]:
        return [
            CopyField(item["id"], item["source"], False, frozenset(item.get("existing", {})))
            for item in _export("shared", selector)["items"]
        ]

    def fields_for_apply(self, identifiers: set[str], selector: str | None) -> list[CopyField]:
        return [field for field in self.extract() if field.id in identifiers]

    def prepare_updates(self, fields, translations, locales, selector=None) -> dict[Path, str]:
        path = LUA_ROOT / "src/community/shared-translations-data.lua"
        return {path: apply_shared_translations(path.read_text(encoding="utf-8"), fields, translations, locales)}


class GraphSource:
    """The entire strings.lua file is data owned by one selected graph, not implementation code."""

    def __init__(self, root: Path | None = None):
        self.root = root

    def _item(self, selector: str | None) -> dict:
        if not selector:
            raise LuaTranslationError("graph translation requires a graph ID")
        return _export("graphs", selector, self.root)["items"][0]

    def extract(self, selector: str | None = None) -> list[CopyField]:
        return [CopyField(field["id"], field["source"], False, lua_format=bool(lua_format_tokens(field["source"])))
                for field in self._item(selector)["fields"]]

    def fields_for_apply(self, identifiers: set[str], selector: str | None) -> list[CopyField]:
        return self.extract(selector)

    def prepare_updates(self, fields, translations, locales, selector=None) -> dict[Path, str]:
        path = (LUA_ROOT / self._item(selector)["path"]).resolve()
        root = (self.root or LUA_ROOT / "src/community/graphs").resolve()
        if not path.is_relative_to(root):
            raise LuaTranslationError("graph strings destination is outside the graph source tree")
        lines = ["return {"]
        for field in fields:
            values = {locale: translations[locale][field.id] for locale in locales if locale != "en"}
            table = render_table(field.source, values, locales, "\t")
            lines.append(f"\t[{lua_string(field.id)}] = {table},")
        lines.append("}\n")
        return {path: "\n".join(lines)}


def source_adapter(kind: str) -> SourceAdapter:
    adapters = {"functions": FunctionSource, "shared": SharedSource, "graphs": GraphSource}
    if kind not in adapters:
        raise LuaTranslationError(f"unknown Lua copy source: {kind}")
    return adapters[kind]()


def export_copy(kind: str, selector: str | None = None) -> list[CopyField]:
    return source_adapter(kind).extract(selector)


def _matching_brace(source: str, opening: int) -> int:
    depth = 0
    index = opening
    while index < len(source):
        if source.startswith("--", index):
            long_comment = re.match(r"--\[(=*)\[", source[index:])
            if long_comment:
                closing = "]" + long_comment.group(1) + "]"
                end = source.find(closing, index + long_comment.end())
                index = len(source) if end < 0 else end + len(closing)
            else:
                end = source.find("\n", index)
                index = len(source) if end < 0 else end + 1
            continue
        long_string = re.match(r"\[(=*)\[", source[index:])
        if long_string:
            closing = "]" + long_string.group(1) + "]"
            end = source.find(closing, index + long_string.end())
            if end < 0:
                raise LuaTranslationError("unterminated Lua long string")
            index = end + len(closing)
            continue
        if source[index] in "'\"":
            quote = source[index]
            index += 1
            while index < len(source):
                if source[index] == "\\":
                    index += 2
                elif source[index] == quote:
                    index += 1
                    break
                else:
                    index += 1
            continue
        if source[index] == "{":
            depth += 1
        elif source[index] == "}":
            depth -= 1
            if depth == 0:
                return index
        index += 1
    raise LuaTranslationError("unterminated Lua table")


def _assignment_spans(source: str, name: str) -> list[tuple[int, int, str]]:
    spans: list[tuple[int, int, str]] = []
    for match in re.finditer(rf"(?m)^(?P<indent>[ \t]*){re.escape(name)}\s*=\s*(?P<open>\{{)", source):
        opening = match.start("open")
        spans.append((opening, _matching_brace(source, opening) + 1, match.group("indent")))
    return spans


def apply_function_translations(
    source: str,
    fields: list[CopyField],
    translations: dict[str, dict[str, str]],
    locales: list[str],
) -> str:
    replacements: list[tuple[int, int, str]] = []
    by_suffix = {field.id.split("/", 1)[1]: field for field in fields}
    for name in ("title", "description"):
        spans = _assignment_spans(source, name)
        if len(spans) != 1:
            raise LuaTranslationError(f"expected exactly one {name} translation table")
        field = by_suffix[name]
        start, end, indent = spans[0]
        values = {locale: translations[locale][field.id] for locale in locales if locale != "en"}
        replacements.append((start, end, render_table(field.source, values, locales, indent)))

    config_fields = [field for field in fields if "/config/" in field.id]
    name_spans = _assignment_spans(source, "name")
    if len(name_spans) != len(config_fields):
        raise LuaTranslationError(
            f"expected {len(config_fields)} inline config name tables, found {len(name_spans)}"
        )
    for field, (start, end, indent) in zip(config_fields, name_spans, strict=True):
        values = {locale: translations[locale][field.id] for locale in locales if locale != "en"}
        replacements.append((start, end, render_table(field.source, values, locales, indent)))

    for start, end, replacement in sorted(replacements, reverse=True):
        source = source[:start] + replacement + source[end:]
    return source


def apply_shared_translations(
    source: str,
    fields: list[CopyField],
    translations: dict[str, dict[str, str]],
    locales: list[str],
) -> str:
    replacements: list[tuple[int, int, str]] = []
    for field in fields:
        id_match = re.search(rf'_id\s*=\s*{re.escape(json.dumps(field.id))}', source)
        if not id_match:
            raise LuaTranslationError(f"could not locate shared record {field.id}")
        candidates: list[tuple[int, int]] = []
        for opening in (match.start() for match in re.finditer(r"\{", source[:id_match.start()])):
            closing = _matching_brace(source, opening) + 1
            if closing >= id_match.end():
                candidates.append((opening, closing))
        if not candidates:
            raise LuaTranslationError(f"could not locate table for shared record {field.id}")
        start, end = min(candidates, key=lambda span: span[1] - span[0])
        line_start = source.rfind("\n", 0, start) + 1
        indent = source[line_start:start]
        if indent.strip():
            indent = "\t"
        values = {"en": field.source, **{locale: translations[locale][field.id] for locale in locales if locale != "en"}}
        lines = ["{", f'{indent}\t_id = {json.dumps(field.id, ensure_ascii=False)},']
        for locale in locales:
            lines.append(f'{indent}\t["{locale}"] = {lua_string(values[locale], indent + "\t")},')
        lines.append(indent + "}")
        replacements.append((start, end, "\n".join(lines)))
    for start, end, replacement in sorted(replacements, reverse=True):
        source = source[:start] + replacement + source[end:]
    return source
