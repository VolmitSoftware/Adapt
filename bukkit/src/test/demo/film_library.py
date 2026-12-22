"""Rebuild a local film library from reviewed MP4 files and the documentation manifest.

The library stays usable from file://. Rejected takes are identified by SHA-256 so a
subsequent recording of the same ability can replace them without a manual reset.
"""
import argparse
import hashlib
import json
from pathlib import Path
from urllib.parse import quote

from clip_coverage import read_catalog, verified_gameplay, write_coverage


FEATURED = (
    ('Stealth highlights.mp4', 'Stealth highlights'),
    ('Stealth comparison.mp4', 'Compare Stealth'),
    ('Chronos repayments.mp4', 'Chronos repayments'),
)
EXTRAS = (
    ('in-motion.mp4', 'Watch the highlights'),
    ('three-views.mp4', 'Compare clients'),
    ('gravity-shift.mp4', 'Gravity Shift'),
    ('progression/all-skills.mp4', '24 skill ceremonies'),
    ('masteries.mp4', '70 Masteries'),
    ('Mutation videos.xlsx', 'Mutation spreadsheet'),
)


def available_links(root: Path, files: tuple[tuple[str, str], ...]) -> str:
    return '\n'.join(f'<a href="{quote(file)}">{label}</a>' for file, label in files if (root / file).is_file())


def validate(root: Path, clips: list[dict], rejected: set[str]) -> None:
    paths = set()
    for clip in clips:
        path = (root / clip['file']).resolve()
        if not path.is_relative_to(root.resolve()) or path.suffix != '.mp4' or path in paths:
            raise ValueError('Invalid or duplicate film path ' + str(path))
        paths.add(path)
        if clip['sha256'] in rejected:
            raise ValueError('Rejected take ' + str(path))
        if clip.get('frames', 0) <= 0 or clip.get('fps', 0) <= 0:
            raise ValueError('Missing duration for ' + str(path))
        if not (clip.get('width') or 0) > 0 or not (clip.get('height') or 0) > 0:
            raise ValueError('Missing resolution for ' + str(path))
        if clip['category'] in ('Mutations', 'Adaptations', 'Upgrades') and not verified_gameplay(clip):
            raise ValueError('Unverified gameplay in ' + str(path))
        with path.open('rb') as stream:
            if hashlib.file_digest(stream, 'sha256').hexdigest() != clip['sha256']:
                raise ValueError('Clip does not match receipt for ' + str(path))


def publish(root: Path, clips: list[dict], catalog: dict[str, dict], attempts: set[str], rejected: set[str]) -> None:
    validate(root, clips, rejected)
    template = Path(__file__).with_suffix('.html').read_text(encoding='utf-8')
    template = template.replace('<!-- featured -->', available_links(root, FEATURED))
    template = template.replace('<!-- extras -->', available_links(root, EXTRAS))
    # Never allow a title or command reply to close the embedded data script.
    page = template.replace('__CLIPS__', json.dumps(clips).replace('<', r'\u003c'))
    write_coverage(root / 'coverage.tsv.tmp', catalog, clips, attempts)
    (root / 'clips.json.tmp').write_text(json.dumps(clips, indent=2) + '\n', encoding='utf-8')
    (root / 'index.html.tmp').write_text(page, encoding='utf-8')
    for name in ('coverage.tsv', 'clips.json', 'index.html'):
        (root / (name + '.tmp')).replace(root / name)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('library', type=Path)
    parser.add_argument('manifest', type=Path)
    parser.add_argument('--rejected', type=Path, help='JSON object mapping discarded hashes to reasons')
    args = parser.parse_args()
    clips = json.loads((args.library / 'clips.json').read_text())
    rejected = set(json.loads(args.rejected.read_text())) if args.rejected else set()
    attempts = {c['gameplay_id'] for c in clips if 'gameplay_id' in c}
    coverage = args.library / 'coverage.tsv'
    if coverage.exists():
        import csv
        with coverage.open(newline='') as stream:
            attempts.update(r['id'] for r in csv.DictReader(stream, delimiter='\t') if r['recording'] == 'needs review')
    publish(args.library, [c for c in clips if c['sha256'] not in rejected], read_catalog(args.manifest), attempts, rejected)


if __name__ == '__main__':
    main()
