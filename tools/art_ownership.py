#!/usr/bin/env python3
"""Ownership and manifest boundary guard for Immersive Brewing art pipelines.

Normalizes repository-relative POSIX paths, validates art/authored_manifest.json, expands
inferred animation siblings, PNG .mcmeta sidecars, and protected assets (such as logo.png),
and rejects missing manifests, out-of-root paths, duplicate entries, and any overlap between
legacy generators and authored/protected assets BEFORE any file is written.
"""
from __future__ import annotations

import json
from pathlib import Path
from typing import Iterable

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_MANIFEST = ROOT / "art/authored_manifest.json"
MANIFEST_SECTIONS = ("textures", "models", "rigs", "animations", "particles", "java", "protected")


class OwnershipError(ValueError):
    """Raised when art manifest or generator ownership invariants are violated."""


def normalize_repo_path(raw: str, root: Path = ROOT) -> str:
    """Normalize a path string to a clean repo-relative POSIX path, rejecting root escapes."""
    if not isinstance(raw, str) or not raw.strip():
        raise OwnershipError(f"Invalid empty path entry: {raw!r}")
    if "\\" in raw:
        raw = raw.replace("\\", "/")
    root_resolved = root.resolve()
    candidate = Path(raw)
    if candidate.is_absolute():
        resolved = candidate.resolve()
    else:
        resolved = (root_resolved / candidate).resolve()
    try:
        rel = resolved.relative_to(root_resolved)
    except ValueError as exc:
        raise OwnershipError(f"Path escapes repository root: {raw!r}") from exc
    posix = rel.as_posix()
    if not posix or posix == ".":
        raise OwnershipError(f"Path resolves to repository root itself: {raw!r}")
    return posix


def inferred_siblings(path_posix: str, root: Path = ROOT) -> set[str]:
    """Return inferred sibling ownership paths (geo -> animation, png -> existing .mcmeta)."""
    extra: set[str] = set()
    if "/geo/" in path_posix and path_posix.endswith(".geo.json"):
        prefix, rest = path_posix.split("/geo/", 1)
        rig_name = rest[:-len(".geo.json")]
        extra.add(f"{prefix}/animations/{rig_name}.animation.json")
    if path_posix.endswith(".png"):
        mcmeta_rel = f"{path_posix}.mcmeta"
        if (root / mcmeta_rel).is_file():
            extra.add(mcmeta_rel)
    return extra


def load_manifest(manifest_path: Path | None = None, root: Path = ROOT) -> dict[str, list[str]]:
    """Load and validate art/authored_manifest.json, rejecting missing files, escapes, and duplicates."""
    path = manifest_path if manifest_path is not None else (root / "art/authored_manifest.json")
    if not path.is_file():
        raise OwnershipError(f"Missing art ownership manifest: {path}")
    try:
        raw = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise OwnershipError(f"Invalid JSON in manifest {path}: {exc}") from exc
    if not isinstance(raw, dict):
        raise OwnershipError(f"Manifest {path} must be a JSON object")

    normalized: dict[str, list[str]] = {}
    seen_all: dict[str, str] = {}
    for section in MANIFEST_SECTIONS:
        entries = raw.get(section, [])
        if entries is None:
            entries = []
        if not isinstance(entries, list):
            raise OwnershipError(f"Manifest section '{section}' must be a list")
        sec_list: list[str] = []
        seen_sec: set[str] = set()
        for entry in entries:
            norm = normalize_repo_path(entry, root=root)
            if norm in seen_sec:
                raise OwnershipError(f"Duplicate entry in manifest section '{section}': {norm}")
            if norm in seen_all:
                raise OwnershipError(
                    f"Duplicate entry across manifest sections ('{seen_all[norm]}' and '{section}'): {norm}"
                )
            seen_sec.add(norm)
            seen_all[norm] = section
            sec_list.append(norm)
        normalized[section] = sec_list
    return normalized


def authored_paths(
    manifest_path: Path | None = None,
    root: Path = ROOT,
    *,
    include_inferred: bool = True,
    include_protected: bool = True,
    include_java: bool = True,
) -> set[str]:
    """Return all normalized repo-relative paths owned by the authored manifest."""
    manifest = load_manifest(manifest_path=manifest_path, root=root)
    owned: set[str] = set()
    for section, entries in manifest.items():
        if section == "protected" and not include_protected:
            continue
        if section == "java" and not include_java:
            continue
        for entry in entries:
            owned.add(entry)
            if include_inferred:
                owned.update(inferred_siblings(entry, root=root))
    return owned


def assert_no_overlap(
    generated_paths: Iterable[str],
    *,
    generator_name: str,
    manifest_path: Path | None = None,
    root: Path = ROOT,
) -> set[str]:
    """Validate generated paths against root bounds, duplicates, and authored/protected ownership."""
    owned = authored_paths(manifest_path=manifest_path, root=root, include_inferred=True, include_protected=True)
    normalized_gen: set[str] = set()
    for raw in generated_paths:
        norm = normalize_repo_path(raw, root=root)
        if norm in normalized_gen:
            raise OwnershipError(f"{generator_name}: duplicate generated output path: {norm}")
        normalized_gen.add(norm)
    overlap = sorted(normalized_gen & owned)
    if overlap:
        raise OwnershipError(
            f"{generator_name}: refuses to overwrite authored/protected asset(s): {', '.join(overlap)}"
        )
    return normalized_gen
