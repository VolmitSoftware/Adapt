"""Join gameplay footage to the documentation inventory without counting alternate takes twice."""
from __future__ import annotations

import csv
import json
from collections import defaultdict
from pathlib import Path


def read_catalog(path: Path) -> dict[str, dict]:
    catalog = {}
    for line in path.read_text().splitlines():
        row = json.loads(line)
        if row['population'] == 'ui':
            continue
        key = row['id']
        if key in catalog:
            raise ValueError('Duplicate documentation ID ' + key)
        catalog[key] = row
    return catalog


def gameplay_id(stem: str) -> str:
    kind, skill, key = stem.split('-', 2)
    if kind == 'abilities':
        partner, slot = key.rsplit('-', 1)
        return f'ability:{skill}-{partner}:{slot}'
    if kind == 'upgrades':
        return f'upgrade:adapt:{skill}/upgrade/{key.partition("#")[0]}'
    if kind == 'base':
        if skill == 'chronos' and key == 'rewind-manual':
            key = 'rewind'
        segment = {'axes': 'axe', 'swords': 'sword', 'taming': 'tame', 'golemancy': 'golem'}.get(skill, skill)
        return f'base:adapt:{segment}/{key}'
    raise ValueError('Unknown take ' + stem)


def verified_gameplay(clip: dict) -> bool:
    checks = clip.get('assertions')
    return (bool(clip.get('gameplay_id')) and clip.get('passed') is True and clip.get('truncated') is False
            and isinstance(checks, list) and bool(checks)
            and all(isinstance(check, str) and check.startswith('PASS ') for check in checks))


def write_coverage(path: Path, catalog: dict[str, dict], clips: list[dict], attempts: set[str]) -> None:
    evidence = defaultdict(list)
    names = {}
    for clip in clips:
        if 'gameplay_id' not in clip:
            continue
        key = clip['gameplay_id']
        if key not in catalog:
            raise ValueError('Unknown gameplay ID ' + key)
        if verified_gameplay(clip):
            evidence[key].append(clip['file'])
            if clip.get('ability_name'):
                names[key] = clip['ability_name']
    with path.open('w', newline='') as stream:
        writer = csv.writer(stream, delimiter='\t', lineterminator='\n')
        writer.writerow(['id', 'name', 'recording', 'videos'])
        for key, row in sorted(catalog.items()):
            status = 'passed' if key in evidence else 'needs review' if key in attempts else 'pending'
            name = row.get('name') or names.get(key) or row['adaptations'][0].split('/')[-1].replace('_', ' ')
            writer.writerow([key, name, status, ' | '.join(sorted(evidence[key]))])
