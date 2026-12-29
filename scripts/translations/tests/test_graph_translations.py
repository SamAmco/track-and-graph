"""Offline graph translation tests: real Lua extraction and fake provider responses."""
from __future__ import annotations

import contextlib
import io
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from apply_lua_catalog_draft import prepare_draft_updates
from languages import TranslationTarget
from lua_catalog import CopyField, LuaTranslationError, source_manifest, validate_values, lua_string
from lua_translation_sources import GraphSource, LUA_ROOT
from providers.base import TranslationResult
from translate_lua_catalog import generate_draft


class FakeTranslator:
    def __init__(self, invalid: bool = False):
        self.calls = []
        self.invalid = invalid

    def translate(self, *, instructions, source_text):
        self.calls.append(source_text)
        entries = json.loads(source_text)["entries"]
        if self.invalid:
            return TranslationResult('{"translations":[', {})
        return TranslationResult(json.dumps({"translations": [
            {"id": entry["id"], "value": "Fixture " + entry["value"]} for entry in entries
        ]}), {"input_tokens": 1})


class GraphTranslationsTest(unittest.TestCase):
    def generate(self, directory, fields, translator, **options):
        source = source_manifest("graphs", "fixture", fields)
        with contextlib.redirect_stdout(io.StringIO()):
            return generate_draft(
                fields, source=source, targets=(TranslationTarget("fr", "French"),),
                output_root=Path(directory), domain="Fixture domain", translator=translator,
                workers=1, **options,
            )

    def test_real_graph_exports_the_whole_map_with_original_keys(self):
        fields = GraphSource().extract("calendar-heatmap")
        self.assertGreater(len(fields), 20)
        values = {field.id: field for field in fields}
        self.assertEqual("Calendar heatmap", values["title"].source)
        self.assertIn("invalid_range", values)
        self.assertEqual("%s %s", values["sample_amount"].source)
        self.assertTrue(values["sample_amount"].lua_format)
        self.assertTrue(all("/" not in field.id for field in fields))

    def test_graph_flags_are_explicit_and_survive_preview_and_apply(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            package = root / "fixture/package"
            package.mkdir(parents=True)
            (package / "main.lua").write_text('return {id="fixture"}', encoding="utf-8")
            strings = package / "strings.lua"
            strings.write_text('''return {
                literal = { en = "%s" },
                link = { markdown = true, lua_format = true, en = "[%s](https://example.org)" },
            }''', encoding="utf-8")
            adapter = GraphSource(root)
            fields = adapter.extract("fixture")
            by_id = {field.id: field for field in fields}
            self.assertFalse(by_id["literal"].lua_format)
            self.assertTrue(by_id["link"].markdown)
            self.assertTrue(by_id["link"].lua_format)
            with self.assertRaisesRegex(LuaTranslationError, "Markdown|markdown|URL"):
                validate_values([by_id["link"]], {"link": "[%s](https://example.com)"})
            self.assertEqual(0, self.generate(root, fields, FakeTranslator()))
            draft = json.loads((root / "draft.json").read_text(encoding="utf-8"))
            updates = adapter.prepare_updates(fields, draft["translations"], ["en", "fr"], "fixture")
            self.assertTrue((root / "draft.lua").read_text(encoding="utf-8").endswith(updates[strings]))
            strings.write_text(updates[strings], encoding="utf-8")
            self.assertEqual(fields, adapter.extract("fixture"))

    def test_graph_adapter_applies_full_map_without_touching_implementation(self):
        adapter = GraphSource()
        fields = adapter.extract("calendar-heatmap")
        payload = {"source": source_manifest("graphs", "calendar-heatmap", fields),
                   "translations": {"fr": {field.id: "Fixture " + field.source for field in fields}}}
        updates = prepare_draft_updates(payload, ["en", "fr"])
        self.assertEqual(1, len(updates))
        path, text = next(iter(updates.items()))
        self.assertEqual("strings.lua", path.name)
        self.assertIn('["invalid_range"]', text)
        self.assertIn('["fr"]', text)
        self.assertNotEqual(path.read_text(encoding="utf-8"), text)
        with tempfile.TemporaryDirectory() as directory:
            generated = Path(directory) / "strings.lua"
            generated.write_text(text, encoding="utf-8")
            result = subprocess.run(["lua", "-", str(generated)], input=
                'local s=dofile(arg[1]); assert(s.title.fr == "Fixture Calendar heatmap"); '
                'assert(string.format(s.sample_amount.fr, "2", "days") == "Fixture 2 days")',
                capture_output=True, text=True)
            self.assertEqual(0, result.returncode, result.stderr)

    def test_apply_rejects_changed_english_and_incomplete_or_invalid_translations(self):
        fields = GraphSource().extract("calendar-heatmap")
        payload = {"source": source_manifest("graphs", "calendar-heatmap", fields),
                   "translations": {"fr": {field.id: field.source for field in fields}}}
        payload["source"]["fields"]["title"]["english"] = "Previous title"
        with self.assertRaisesRegex(LuaTranslationError, "English source changed"):
            prepare_draft_updates(payload, ["en", "fr"])
        payload["source"] = source_manifest("graphs", "calendar-heatmap", fields)
        del payload["translations"]["fr"]["title"]
        with self.assertRaisesRegex(LuaTranslationError, "complete source"):
            prepare_draft_updates(payload, ["en", "fr"])
        payload["translations"]["fr"]["title"] = ""
        with self.assertRaisesRegex(LuaTranslationError, "non-empty"):
            prepare_draft_updates(payload, ["en", "fr"])

    def test_formatter_validation_preserves_order_count_and_escapes(self):
        fields = [CopyField("format", "%s: %02d %%", False, lua_format=True)]
        self.assertEqual({"format": "Fixture %s: %02d %%"}, validate_values(fields, {"format": "Fixture %s: %02d %%"}))
        for value in ("%s", "%02d: %s %%", "%s: %d %%", "%s: %02d"):
            with self.assertRaisesRegex(LuaTranslationError, "placeholders"):
                validate_values(fields, {"format": value})

    def test_formatter_rejects_unmatched_percent_even_when_all_expected_tokens_remain(self):
        fields = [CopyField("amount", "%s", False, lua_format=True)]
        for value in ("%s %", "%z %s", "%s %2%", "%s %.", "%s %%%"):
            with self.subTest(value=value), self.assertRaisesRegex(LuaTranslationError, "invalid Lua format for amount"):
                validate_values(fields, {"amount": value})
        validate_values([CopyField("plain", "100%", False)], {"plain": "100 %"})

    def test_fake_provider_generation_preserves_keys_and_reuses_valid_draft(self):
        fields = [CopyField("title", "Title", False), CopyField("help", "Help", False)]
        with tempfile.TemporaryDirectory() as directory:
            first = FakeTranslator()
            self.assertEqual(0, self.generate(directory, fields, first))
            self.assertEqual(1, len(first.calls))
            draft = json.loads((Path(directory) / "draft.json").read_text())
            self.assertEqual({"title", "help"}, set(draft["translations"]["fr"]))
            self.assertEqual("Title", draft["source"]["fields"]["title"]["english"])
            self.assertIn('["help"]', (Path(directory) / "draft.lua").read_text())
            second = FakeTranslator()
            self.assertEqual(0, self.generate(directory, fields, second, reuse_responses=True))
            self.assertEqual([], second.calls)

    def test_changed_english_never_reuses_old_draft_or_raw_response(self):
        with tempfile.TemporaryDirectory() as directory:
            self.generate(directory, [CopyField("title", "Old", False)], FakeTranslator())
            changed = [CopyField("title", "New", False)]
            second = FakeTranslator()
            self.assertEqual(0, self.generate(directory, changed, second, reuse_responses=True))
            self.assertEqual(1, len(second.calls))
            draft = json.loads((Path(directory) / "draft.json").read_text())
            self.assertEqual("Fixture New", draft["translations"]["fr"]["title"])

    def test_incomplete_draft_can_recover_from_bound_responses_without_calls(self):
        fields = [CopyField("one", "One", False), CopyField("two", "Two", False)]
        with tempfile.TemporaryDirectory() as directory:
            self.generate(directory, fields, FakeTranslator(), batch_characters=100)
            (Path(directory) / "draft.json").unlink()
            second = FakeTranslator()
            self.assertEqual(0, self.generate(directory, fields, second, reuse_responses=True, batch_characters=100))
            self.assertEqual([], second.calls)

    def test_failed_response_is_retained_and_does_not_produce_complete_fields(self):
        fields = [CopyField("title", "Title", False)]
        with tempfile.TemporaryDirectory() as directory:
            self.assertEqual(1, self.generate(directory, fields, FakeTranslator(invalid=True)))
            self.assertTrue((Path(directory) / "fr.batch-1.failure.lua").exists())
            envelope = json.loads((Path(directory) / "fr.batch-1.response.json").read_text())
            self.assertEqual("Title", envelope["request"]["source"]["fields"]["title"]["english"])
            self.assertEqual('{"translations":[', envelope["response"])
            repaired = FakeTranslator()
            self.assertEqual(0, self.generate(directory, fields, repaired, reuse_responses=True))
            self.assertEqual(1, len(repaired.calls))

    def test_generated_lua_strings_preserve_exact_whitespace_and_control_characters(self):
        for value in ("line\n\n", "line\r\n", "  line\n", "quotes \" and slash \\", "zero\x00one", "brackets ]] and ]=]\n"):
            script = "local s=" + lua_string(value) + "; io.write(s)"
            result = subprocess.run(["lua", "-e", script], capture_output=True)
            self.assertEqual(value.encode(), result.stdout, result.stderr)


if __name__ == "__main__":
    unittest.main()
