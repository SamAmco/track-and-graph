#!/usr/bin/env python3
"""Update and validate the localized in-app announcement index."""

from __future__ import annotations

import argparse
import json
import re
import sys
from urllib.parse import urlsplit
from pathlib import Path


PROJECT_ROOT = Path(__file__).resolve().parents[1]
TRANSLATIONS_DIR = PROJECT_ROOT / "scripts/translations"
sys.path.insert(0, str(TRANSLATIONS_DIR))

from languages import ALL_LANGUAGES  # noqa: E402


CONTENT_ROOT = PROJECT_ROOT / "announcements"
INDEX_PATH = CONTENT_ROOT / "index.json"
DEFAULT_LOCALES = tuple(target.locale for target in ALL_LANGUAGES)
VERSION_RE = re.compile(r"^(\d+)\.(\d+)\.(\d+)(?:-(.+))?$")
REVIEW_ONLY_MARKER = "<!-- REVIEW-ONLY-COMMITS: remove before translation/publishing -->"


class IndexError(ValueError):
    pass


def validate_version(version: str) -> None:
    if not isinstance(version, str) or not VERSION_RE.fullmatch(version):
        raise IndexError(f"Invalid app version: {version!r}")


def read_index(path: Path = INDEX_PATH) -> dict[str, object]:
    try:
        value = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as error:
        raise IndexError(f"Could not read {path}: {error}") from error
    if not isinstance(value, dict) or set(value) != {"changelogs", "announcements"}:
        raise IndexError(f"{path}: expected 'changelogs' and 'announcements' objects")
    if not isinstance(value["changelogs"], dict):
        raise IndexError(f"{path}: 'changelogs' must be an object")
    if not isinstance(value["announcements"], dict):
        raise IndexError(f"{path}: 'announcements' must be an object")
    return value


def write_index(index: dict, path: Path) -> None:
    feed = index.get("announcements")
    if feed is not None:
        index["announcements"] = dict(sorted(feed.items(), key=lambda item: int(item[0]), reverse=True))
    path.write_text(json.dumps(index, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def safe_markdown_path(value: object, root: Path) -> bool:
    if not isinstance(value, str):
        return False
    try:
        uri = urlsplit(value)
    except ValueError:
        return False
    return (not uri.scheme and not uri.netloc and not uri.query and not uri.fragment
            and not any(char.isspace() or ord(char) < 32 or char in "%\\?#" for char in value)
            and not Path(value).is_absolute() and not {"..", "."} & set(value.split("/"))
            and (root / value).resolve().is_relative_to(root.resolve())
            and value.endswith(".md"))


def update_announcement(revision: int, directory: str, min_app_version: str, *,
                        content_root: Path = CONTENT_ROOT,
                        index_path: Path = INDEX_PATH,
                        locales: tuple[str, ...] | None = None,
                        app_release_version: str | None = None) -> dict:
    validate_version(min_app_version)
    if app_release_version is not None:
        validate_version(app_release_version)
        if app_release_version != min_app_version:
            raise IndexError("App release version must equal the minimum app version")
    if not 0 < revision <= 9223372036854775807:
        raise IndexError("Revision must be a positive signed 64-bit integer")
    folder = content_root / directory
    if not directory or not folder.resolve().is_relative_to(content_root.resolve()):
        raise IndexError("Announcement directory must be inside announcements/")
    if not folder.is_dir() or not (folder / "en.md").is_file():
        raise IndexError(f"Missing English announcement: {folder / 'en.md'}")
    supported = locales or DEFAULT_LOCALES
    disk_locales = {path.stem for path in folder.glob("*.md")}
    if disk_locales - set(supported):
        raise IndexError(f"Unsupported locales: {sorted(disk_locales - set(supported))}")
    entries = {locale: (folder / f"{locale}.md").relative_to(content_root).as_posix()
               for locale in supported if locale in disk_locales}
    if not all(safe_markdown_path(path, content_root) for path in entries.values()):
        raise IndexError("Announcement paths must be URI-safe relative Markdown paths (no spaces or URL escapes)")
    index = read_index(index_path)
    feed = index["announcements"]
    key = str(revision)
    if key not in feed and revision <= max(map(int, feed), default=0):
        raise IndexError("New announcement revisions must exceed every existing revision")
    existing = feed.get(key)
    if existing is not None:
        if app_release_version is None:
            app_release_version = existing.get("appReleaseVersion")
        if (existing["minAppVersion"] != min_app_version or
                existing.get("appReleaseVersion") != app_release_version):
            raise IndexError("Cannot repurpose an existing revision or change its version constraint")
    if app_release_version is not None and any(
        entry.get("appReleaseVersion") == app_release_version
        for other_key, entry in feed.items() if other_key != key
    ):
        raise IndexError("An announcement already exists for that app release")
    entry = {"minAppVersion": min_app_version, "locales": entries}
    if app_release_version is not None:
        entry["appReleaseVersion"] = app_release_version
    feed[key] = entry
    write_index(index, index_path)
    return index


def announcement_issues(index: dict, root: Path, supported: tuple[str, ...]) -> list[str]:
    issues = []
    feed = index["announcements"]
    revisions = list(feed)
    if any(not re.fullmatch(r"[1-9][0-9]*", key) or int(key) > 9223372036854775807 for key in revisions):
        return ["announcement revisions must be positive signed 64-bit integers"]
    if revisions != sorted(revisions, key=int, reverse=True):
        issues.append("announcement revisions are not ordered newest-first")
    release_versions = set()
    referenced = set()
    for revision, entry in feed.items():
        prefix = f"announcement {revision}"
        if not isinstance(entry, dict) or not {"minAppVersion", "locales"} <= set(entry) <= {"minAppVersion", "appReleaseVersion", "locales"}:
            issues.append(f"{prefix}: expected minAppVersion, locales and optional appReleaseVersion")
            continue
        for field in ("minAppVersion", "appReleaseVersion"):
            if field in entry:
                try:
                    validate_version(entry[field])
                except (IndexError, TypeError):
                    issues.append(f"{prefix}: invalid {field}")
        entries = entry["locales"]
        if not isinstance(entries, dict):
            issues.append(f"{prefix}: locales must be an object")
            continue
        if "en" not in entries or set(entries) - set(supported):
            issues.append(f"{prefix}: requires English and supported locales only")
        if list(entries) != [locale for locale in supported if locale in entries]:
            issues.append(f"{prefix}: locales are not in language-manifest order")
        release = entry.get("appReleaseVersion")
        if release is not None:
            if not isinstance(release, str):
                issues.append(f"{prefix}: invalid appReleaseVersion")
                continue
            if release in release_versions:
                issues.append(f"{prefix}: duplicate appReleaseVersion")
            release_versions.add(release)
            if entry["minAppVersion"] != release:
                issues.append(f"{prefix}: release must match its minimum app version")
        for locale, value in entries.items():
            if not isinstance(value, str):
                issues.append(f"{prefix}/{locale}: path must be a string")
                continue
            path = root / value
            if not safe_markdown_path(value, root):
                issues.append(f"{prefix}/{locale}: expected a relative Markdown path inside announcements/")
                continue
            referenced.add(path.resolve())
            if not path.is_file():
                issues.append(f"{prefix}/{locale}: missing {path}")
            elif REVIEW_ONLY_MARKER in path.read_text(encoding="utf-8"):
                issues.append(f"{prefix}/{locale}: remove the review-only commit inventory before publishing")
    for path in root.rglob("*.md"):
        if path.resolve() not in referenced:
            issues.append(f"{path.relative_to(root)}: Markdown file is missing from announcements")
    return issues


def validation_issues(
    *,
    content_root: Path = CONTENT_ROOT,
    index_path: Path = INDEX_PATH,
    locales: tuple[str, ...] | None = None,
) -> tuple[str, ...]:
    supported = locales or DEFAULT_LOCALES
    try:
        index = read_index(index_path)
    except IndexError as error:
        return (str(error),)
    return tuple(announcement_issues(index, content_root, supported))


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    subparsers = parser.add_subparsers(dest="command", required=True)
    subparsers.add_parser("validate")
    update = subparsers.add_parser("update")
    update.add_argument("revision", type=int)
    update.add_argument("directory")
    update.add_argument("--min-app-version", required=True)
    update.add_argument("--app-release-version")
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    try:
        if args.command == "update":
            update_announcement(args.revision, args.directory, args.min_app_version,
                                app_release_version=args.app_release_version)
            return 0
        issues = validation_issues()
        if issues:
            for issue in issues:
                print(f"error: {issue}", file=sys.stderr)
            return 1
        print(f"Validated {INDEX_PATH}")
        return 0
    except IndexError as error:
        print(f"error: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
