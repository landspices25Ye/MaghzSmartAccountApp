#!/usr/bin/env python3
"""Semantic version & tag resolver for Mohaseb AI Android CI/CD releases."""

from __future__ import annotations

import argparse
import os
import re
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

SEMVER_TAG_RE = re.compile(r"^[vV]?(\d+)\.(\d+)\.(\d+)$")
SIMPLE_VER_RE = re.compile(r"^[vV]?(\d+)\.(\d+)(?:\.(\d+))?$")


def run_git(args: list[str], check: bool = True) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        ["git", *args],
        text=True,
        capture_output=True,
        check=check,
    )


def parse_semver(raw: str) -> tuple[int, int, int] | None:
    match = SIMPLE_VER_RE.match(raw.strip())
    if not match:
        return None
    major = int(match.group(1))
    minor = int(match.group(2))
    patch = int(match.group(3) or 0)
    return (major, minor, patch)


def format_semver(ver: tuple[int, int, int]) -> str:
    return f"{ver[0]}.{ver[1]}.{ver[2]}"


def read_version_properties(path: Path) -> tuple[str, int]:
    version_name = "0.4.0"
    version_code = 4
    if not path.exists():
        return version_name, version_code

    for line in path.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#") or "=" not in stripped:
            continue
        key, value = stripped.split("=", 1)
        key = key.strip()
        value = value.strip()
        if key == "VERSION_NAME" and value:
            version_name = value
        elif key == "VERSION_CODE":
            try:
                version_code = max(1, int(value))
            except ValueError:
                pass
    return version_name, version_code


def write_version_properties(path: Path, version_name: str, version_code: int) -> None:
    content = (
        "# Single source of truth for Mohaseb AI application versioning.\n"
        "# Updated automatically by the GitHub Actions release workflow on pushes.\n"
        f"VERSION_NAME={version_name}\n"
        f"VERSION_CODE={version_code}\n"
    )
    path.write_text(content, encoding="utf-8")


def list_semver_tags() -> list[tuple[tuple[int, int, int], str]]:
    res = run_git(["tag", "--list"], check=False)
    if res.returncode != 0:
        return []
    found: list[tuple[tuple[int, int, int], str]] = []
    for line in res.stdout.splitlines():
        tag = line.strip()
        parsed = parse_semver(tag)
        if parsed is not None:
            found.append((parsed, tag))
    found.sort(key=lambda item: item[0])
    return found


def tag_exists(tag_name: str) -> bool:
    for candidate in {tag_name, tag_name.lstrip("vV"), f"v{tag_name.lstrip('vV')}"}:
        res = run_git(["rev-parse", "-q", "--verify", f"refs/tags/{candidate}"], check=False)
        if res.returncode == 0:
            return True
    return False


def detect_bump_from_commits(since_tag: str | None) -> str:
    log_range = f"{since_tag}..HEAD" if since_tag else "-n 1"
    args = ["log", log_range, "--pretty=%s%n%b"] if since_tag else ["log", "-n", "1", "--pretty=%s%n%b"]
    res = run_git(args, check=False)
    messages = res.stdout if res.returncode == 0 else ""

    if not messages.strip():
        return "patch"

    lower = messages.lower()
    if "breaking change" in lower or "[major]" in lower or re.search(r"^[a-z]+(\([^)]+\))?!:", messages, re.MULTILINE):
        return "major"
    if "[minor]" in lower or re.search(r"^feat(\([^)]+\))?:", messages, re.MULTILINE | re.IGNORECASE):
        return "minor"
    return "patch"


def bump_semver(ver: tuple[int, int, int], bump_type: str) -> tuple[int, int, int]:
    major, minor, patch = ver
    if bump_type == "major":
        return (major + 1, 0, 0)
    if bump_type == "minor":
        return (major, minor + 1, 0)
    return (major, minor, patch + 1)


def resolve_version(
    props_path: Path,
    event_name: str,
    ref: str,
    ref_name: str,
    input_tag: str,
    bump_type: str,
    run_number: int,
    apply_write: bool,
) -> dict[str, str]:
    prop_ver_str, prop_code = read_version_properties(props_path)
    prop_ver = parse_semver(prop_ver_str) or (0, 4, 0)
    build_date = datetime.now(timezone.utc).strftime("%Y-%m-%d")

    existing_tags = list_semver_tags()
    highest_tag_ver, highest_tag_name = existing_tags[-1] if existing_tags else (None, None)

    # Case 1: Triggered directly by pushing a Git tag (e.g. git tag v0.5.0 && git push origin v0.5.0)
    if event_name == "push" and ref.startswith("refs/tags/"):
        raw_tag = ref_name.strip()
        clean_version = raw_tag.lstrip("vV") or format_semver(prop_ver)
        parsed_tag = parse_semver(clean_version)
        if parsed_tag == prop_ver:
            resolved_code = prop_code
        elif parsed_tag is not None and parsed_tag > prop_ver:
            resolved_code = max(prop_code + 1, run_number)
        else:
            resolved_code = prop_code

        return {
            "raw_tag": raw_tag,
            "release_tag": raw_tag,
            "version_name": clean_version,
            "version_code": str(resolved_code),
            "build_date": build_date,
            "should_commit_props": "false",
            "should_create_tag": "false",
            "publish_release": "true",
        }

    # Case 2: Manual workflow_dispatch with an explicit tag/version name
    clean_input_tag = input_tag.strip()
    if event_name == "workflow_dispatch" and clean_input_tag:
        release_tag = clean_input_tag if clean_input_tag.startswith(("v", "V")) else f"v{clean_input_tag}"
        clean_version = release_tag.lstrip("vV")
        already_tagged = tag_exists(release_tag)
        parsed_manual = parse_semver(clean_version)

        if already_tagged:
            resolved_code = prop_code if parsed_manual == prop_ver else max(prop_code, run_number)
            should_commit = "false"
        else:
            resolved_code = prop_code if parsed_manual == prop_ver else (prop_code + 1)
            should_commit = "true" if (clean_version != prop_ver_str or resolved_code != prop_code) else "false"
            if apply_write and should_commit == "true":
                write_version_properties(props_path, clean_version, resolved_code)

        return {
            "raw_tag": release_tag,
            "release_tag": release_tag,
            "version_name": clean_version,
            "version_code": str(resolved_code),
            "build_date": build_date,
            "should_commit_props": should_commit,
            "should_create_tag": "false" if already_tagged else "true",
            "publish_release": "true",
        }

    # Case 3: Push to main/master or manual workflow_dispatch with auto/patch/minor/major bump
    base_ver = max(prop_ver, highest_tag_ver) if highest_tag_ver is not None else prop_ver
    base_tag = f"v{format_semver(base_ver)}"

    # If the currently pinned version (e.g. 0.4.0) has NOT been tagged on GitHub yet and bump is auto,
    # mint the pinned release (v0.4.0) first without bumping past it.
    if bump_type in ("", "auto") and not tag_exists(base_tag):
        target_version = format_semver(base_ver)
        target_code = prop_code
        release_tag = base_tag
        should_commit = "true" if (target_version != prop_ver_str or target_code != prop_code) else "false"
        if apply_write and should_commit == "true":
            write_version_properties(props_path, target_version, target_code)
        return {
            "raw_tag": release_tag,
            "release_tag": release_tag,
            "version_name": target_version,
            "version_code": str(target_code),
            "build_date": build_date,
            "should_commit_props": should_commit,
            "should_create_tag": "true",
            "publish_release": "true",
        }

    effective_bump = bump_type if bump_type in ("major", "minor", "patch") else detect_bump_from_commits(highest_tag_name)
    next_ver = bump_semver(base_ver, effective_bump)

    while tag_exists(f"v{format_semver(next_ver)}"):
        next_ver = (next_ver[0], next_ver[1], next_ver[2] + 1)

    target_version = format_semver(next_ver)
    target_code = max(prop_code + 1, 1)
    release_tag = f"v{target_version}"

    if apply_write:
        write_version_properties(props_path, target_version, target_code)

    return {
        "raw_tag": release_tag,
        "release_tag": release_tag,
        "version_name": target_version,
        "version_code": str(target_code),
        "build_date": build_date,
        "should_commit_props": "true",
        "should_create_tag": "true",
        "publish_release": "true",
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Resolve and bump Android app version and Git tag.")
    parser.add_argument("--props", default="version.properties", help="Path to version.properties")
    parser.add_argument("--write", action="store_true", help="Write updated version.properties")
    parser.add_argument("--github-output", default=os.environ.get("GITHUB_OUTPUT", ""), help="GITHUB_OUTPUT path")
    args = parser.parse_args()

    result = resolve_version(
        props_path=Path(args.props),
        event_name=os.environ.get("GITHUB_EVENT_NAME", "push"),
        ref=os.environ.get("GITHUB_REF", ""),
        ref_name=os.environ.get("GITHUB_REF_NAME", ""),
        input_tag=os.environ.get("INPUT_TAG_NAME", ""),
        bump_type=os.environ.get("INPUT_BUMP_TYPE", "auto"),
        run_number=int(os.environ.get("GITHUB_RUN_NUMBER", "1") or "1"),
        apply_write=args.write,
    )

    if args.github_output:
        with open(args.github_output, "a", encoding="utf-8") as fh:
            for k, v in result.items():
                fh.write(f"{k}={v}\n")

    for k, v in result.items():
        print(f"{k}={v}")

    return 0


if __name__ == "__main__":
    sys.exit(main())
