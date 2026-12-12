#!/usr/bin/env python3

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path


SCRIPTS_DIR = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(SCRIPTS_DIR))

from announcement_index import (IndexError, REVIEW_ONLY_MARKER, read_index,
                                    update_announcement, validation_issues)


class AnnouncementIndexTest(unittest.TestCase):
    def make_repo(self, root: Path) -> tuple[Path, Path]:
        announcements = root / "announcements"
        announcements.mkdir()
        index = announcements / "index.json"
        index.write_text('{"changelogs": {}, "announcements": {}}\n', encoding="utf-8")
        return announcements, index

    def test_update_discovers_files_orders_revisions_and_preserves_legacy(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            root, index = self.make_repo(Path(temp))
            frozen = {"1.0.0": {"en": "1.0.0/en.md"}}
            index.write_text(json.dumps({"changelogs": frozen, "announcements": {}}))
            for revision, directory in ((1, "1.0.0"), (2, "functions/new")):
                folder = root / directory
                folder.mkdir(parents=True)
                (folder / "fr.md").write_text("French")
                (folder / "en.md").write_text("English")
                update_announcement(revision, directory, "1.0.0", content_root=root,
                                    index_path=index, locales=("en", "de", "fr"),
                                    app_release_version="1.0.0" if revision == 1 else None)
            value = json.loads(index.read_text())
            self.assertEqual(frozen, value["changelogs"])
            self.assertEqual(["2", "1"], list(value["announcements"]))
            self.assertEqual({"en": "functions/new/en.md", "fr": "functions/new/fr.md"},
                             value["announcements"]["2"]["locales"])
            self.assertEqual((), validation_issues(content_root=root, index_path=index,
                                                  locales=("en", "de", "fr")))

    def test_validation_reports_unindexed_and_missing_files(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            root, index = self.make_repo(Path(temp))
            folder = root / "news"
            folder.mkdir()
            (folder / "en.md").write_text("English")
            (folder / "fr.md").write_text("French")
            index.write_text(json.dumps({"changelogs": {}, "announcements": {
                "1": {"minAppVersion": "1.0.0", "locales": {
                    "en": "news/en.md", "de": "news/de.md"}}}}))
            issues = validation_issues(content_root=root, index_path=index, locales=("en", "de", "fr"))
            self.assertTrue(any("missing" in issue and "de.md" in issue for issue in issues))
            self.assertIn("news/fr.md: Markdown file is missing from announcements", issues)

    def test_validation_rejects_review_only_commit_inventory(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            announcements, index = self.make_repo(Path(temp))
            directory = announcements / "1.0.0"
            directory.mkdir()
            (directory / "en.md").write_text(
                f"## Feature\n\n{REVIEW_ONLY_MARKER}\n- abc123 Internal change\n",
                encoding="utf-8",
            )
            update_announcement(
                1, "1.0.0", "1.0.0",
                content_root=announcements,
                index_path=index,
                locales=("en",),
            )

            issues = validation_issues(
                content_root=announcements,
                index_path=index,
                locales=("en",),
            )

        self.assertTrue(any("review-only commit inventory" in issue for issue in issues))

    def test_legacy_only_index_is_rejected_without_rewriting_it(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            root, index = self.make_repo(Path(temp))
            original = '{"changelogs": {}}\n'
            index.write_text(original)
            with self.assertRaises(IndexError):
                read_index(index)
            self.assertEqual(original, index.read_text())

    def test_general_announcement_survives_release_updates(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            root, index = self.make_repo(Path(temp))
            for directory in ("1.0.0", "graphs/heatmap", "2.0.0"):
                folder = root / directory
                folder.mkdir(parents=True)
                (folder / "en.md").write_text("# News")
            update_announcement(1, "1.0.0", "1.0.0", content_root=root, index_path=index, locales=("en",), app_release_version="1.0.0")
            update_announcement(2, "graphs/heatmap", "1.0.0", content_root=root,
                                index_path=index, locales=("en",))
            update_announcement(3, "2.0.0", "2.0.0", content_root=root, index_path=index, locales=("en",), app_release_version="2.0.0")
            update_announcement(1, "1.0.0", "1.0.0", content_root=root, index_path=index, locales=("en",), app_release_version="1.0.0")
            value = json.loads(index.read_text())
            self.assertEqual(["3", "2", "1"], list(value["announcements"]))
            self.assertEqual("graphs/heatmap/en.md", value["announcements"]["2"]["locales"]["en"])
            self.assertEqual((), validation_issues(content_root=root, index_path=index, locales=("en",)))

    def test_announcement_cannot_repurpose_release_or_change_constraint(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            root, index = self.make_repo(Path(temp))
            folder = root / "1.0.0"
            folder.mkdir()
            (folder / "en.md").write_text("News")
            update_announcement(1, "1.0.0", "1.0.0", content_root=root, index_path=index, locales=("en",), app_release_version="1.0.0")
            for revision, minimum in ((1, "2.0.0"), (0, "1.0.0"), (2**63, "1.0.0")):
                with self.assertRaises(IndexError):
                    update_announcement(revision, "1.0.0", minimum, content_root=root,
                                        index_path=index, locales=("en",))
            update_announcement(3, "1.0.0", "1.0.0", content_root=root, index_path=index, locales=("en",))
            with self.assertRaises(IndexError):
                update_announcement(2, "1.0.0", "1.0.0", content_root=root, index_path=index, locales=("en",))
            with self.assertRaises(IndexError):
                update_announcement(3, "1.0.0", "2.0.0", content_root=root, index_path=index, locales=("en",))

    def test_feed_validation_rejects_invalid_metadata_and_paths(self) -> None:
        cases = (
            ({"0": {}}, "positive signed"),
            ({str(2**63): {}}, "positive signed"),
            ({"1": {"locales": {}}}, "expected minAppVersion"),
            ({"1": {"minAppVersion": "bad", "locales": {"en": "news/en.md"}}}, "invalid minAppVersion"),
            ({"1": {"minAppVersion": "1.0.0", "locales": {"en": "../outside.md"}}}, "relative Markdown path"),
            ({"1": {"minAppVersion": "1.0.0", "locales": {"en": "news folder/en.md"}}}, "relative Markdown path"),
            ({"1": {"minAppVersion": "1.0.0", "locales": {"en": "news/en.md?query"}}}, "relative Markdown path"),
            ({"1": {"minAppVersion": "1.0.0", "locales": {"fr": "news/fr.md"}}}, "requires English"),
        )
        for feed, message in cases:
            with self.subTest(message=message), tempfile.TemporaryDirectory() as temp:
                root, index = self.make_repo(Path(temp))
                index.write_text(json.dumps({"changelogs": {}, "announcements": feed}))
                self.assertTrue(any(message in issue for issue in validation_issues(
                    content_root=root, index_path=index, locales=("en", "fr"))))

    def test_feed_validation_reports_unindexed_arbitrary_directories(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            root, index = self.make_repo(Path(temp))
            folder = root / "graphs"
            folder.mkdir()
            (folder / "en.md").write_text("News")
            index.write_text(json.dumps({"changelogs": {}, "announcements": {}}))
            self.assertIn("graphs/en.md: Markdown file is missing from announcements",
                          validation_issues(content_root=root, index_path=index, locales=("en",)))

    def test_new_release_uses_same_workflow_without_legacy_entry(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            root, index = self.make_repo(Path(temp))
            folder = root / "2.0.0"
            folder.mkdir()
            (folder / "en.md").write_text("Release news")
            update_announcement(1, "2.0.0", "2.0.0", content_root=root, index_path=index,
                                locales=("en",), app_release_version="2.0.0")
            # Copy/translation refresh preserves the release metadata even when omitted.
            (folder / "fr.md").write_text("French")
            update_announcement(1, "2.0.0", "2.0.0", content_root=root, index_path=index,
                                locales=("en", "fr"))
            value = json.loads(index.read_text())
            self.assertEqual({}, value["changelogs"])
            self.assertEqual("2.0.0", value["announcements"]["1"]["appReleaseVersion"])
            self.assertEqual(["en", "fr"], list(value["announcements"]["1"]["locales"]))
            self.assertEqual((), validation_issues(content_root=root, index_path=index,
                                                  locales=("en", "fr")))
            before = index.read_bytes()
            for revision, minimum, release in ((2, "2.0.0", "2.0.0"),
                                               (2, "2.0.0", "3.0.0")):
                with self.assertRaises(IndexError):
                    update_announcement(revision, "2.0.0", minimum, content_root=root,
                                        index_path=index, locales=("en", "fr"),
                                        app_release_version=release)
                self.assertEqual(before, index.read_bytes())

    def test_general_revision_cannot_be_converted_into_release(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            root, index = self.make_repo(Path(temp))
            folder = root / "news"
            folder.mkdir()
            (folder / "en.md").write_text("News")
            update_announcement(1, "news", "1.0.0", content_root=root, index_path=index, locales=("en",))
            with self.assertRaises(IndexError):
                update_announcement(1, "news", "1.0.0", content_root=root, index_path=index,
                                    locales=("en",), app_release_version="1.0.0")


if __name__ == "__main__":
    unittest.main()
