"""Keeps a burner server off GitHub. The built-in locale files go into Adapt's languages folder before the first start, so a case
that opens one never waits on a download (burner servers exhaust the unauthenticated rate limit), and autoUpdateCheck is off.
Adapt's language sync has no setting; it still asks GitHub once and falls back to these files.

Usage: offline_adapt.py <server folder> [<bundle folder>]"""
from __future__ import annotations

import re
import shutil
import sys
from pathlib import Path

BUNDLES: Path = Path(__file__).resolve().parents[5] / 'src/main/resources'


def seed(server: Path, bundles: Path = BUNDLES) -> None:
    data: Path = server / 'plugins' / 'Adapt' if (server / 'plugins').is_dir() else server / 'config' / 'adapt'
    (data / 'languages').mkdir(parents=True, exist_ok=True)
    for bundle in sorted(bundles.glob('*.toml')):
        target: Path = data / 'languages' / bundle.name
        if not target.exists():
            shutil.copyfile(bundle, target)
    config: Path = data / 'adapt.toml'
    text: str = config.read_text() if config.exists() else ''
    if not re.search(r'^autoUpdateCheck\s*=', text, re.MULTILINE):
        config.write_text('autoUpdateCheck = false\n' + text)


if __name__ == '__main__':
    seed(Path(sys.argv[1]), Path(sys.argv[2]) if len(sys.argv) > 2 else BUNDLES)
