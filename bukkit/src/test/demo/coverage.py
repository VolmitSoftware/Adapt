import argparse
import html
import os
import sys
from pathlib import Path
from urllib.parse import quote

sys.path.insert(0, str(Path(__file__).resolve().parent))
import ledger

HAS_CLIP: frozenset[str] = frozenset({'passed', 'ready', 'uploaded', 'accepted'})
UNTESTED_ALIASES: frozenset[str] = frozenset({'pending', 'recording', 'recorded', 'untested'})
LINKED: frozenset[str] = frozenset({'uploaded', 'accepted'})

STYLE: str = '''
:root{color-scheme:light dark;--bg:#fff;--fg:#1a1a1a;--muted:#555;--line:#d4d4d8;--head:#f4f4f5;--link:#0b57d0}
@media (prefers-color-scheme:dark){:root{--bg:#121214;--fg:#ececec;--muted:#a1a1aa;--line:#34343a;--head:#1c1c20;--link:#8ab4f8}}
*{box-sizing:border-box}
body{margin:0;padding:16px;background:var(--bg);color:var(--fg);font:15px/1.4 -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,Helvetica,Arial,sans-serif}
h2{margin:24px 0 8px;font-size:17px}
.counts{margin:0 0 8px;color:var(--muted)}
.scroll{overflow-x:auto;border:1px solid var(--line)}
table{border-collapse:collapse;width:100%;min-width:760px}
th,td{padding:6px 10px;border-bottom:1px solid var(--line);text-align:left;white-space:nowrap}
th{background:var(--head);font-weight:600}
a{color:var(--link)}
'''


def label(row: dict) -> str:
    status: str = row.get('status', 'untested')
    return 'untested' if status in UNTESTED_ALIASES else status


def link(row: dict, page: Path) -> str:
    finals: list[dict] = row.get('finals') or []
    if not finals:
        return ''
    first: dict = finals[0]
    if row.get('status') in LINKED:
        urls: list[str] = row.get('urls') or []
        return urls[0] if urls else ''
    if row.get('status') in HAS_CLIP:
        return quote(os.path.relpath(str(first['path']), page.parent))
    return ''


def cell(value: object) -> str:
    return '<td>' + html.escape('' if value is None else str(value)) + '</td>'


def table(rows: list[dict], page: Path) -> str:
    lines: list[str] = ['<div class="scroll"><table><thead><tr><th>Id</th><th>Adaptation</th><th>Status</th><th>Assertion</th><th>Build</th><th>Minecraft</th><th>Clip</th></tr></thead><tbody>']
    for row in rows:
        versions: str = ' / '.join(str(row[key]) for key in ('mc_client', 'mc_server') if row.get(key))
        target: str = link(row, page)
        anchor: str = '<td><a href="' + html.escape(target) + '">clip</a></td>' if target else '<td></td>'
        lines.append('<tr>' + cell(row['id']) + cell(row.get('adaptation')) + cell(label(row)) + cell(row.get('assertion_result'))
                     + cell(row.get('build_commit')) + cell(versions) + anchor + '</tr>')
    lines.append('</tbody></table></div>')
    return ''.join(lines)


def counts_line(rows: list[dict]) -> str:
    counts: dict[str, int] = {}
    for row in rows:
        counts[row['status']] = counts.get(row['status'], 0) + 1
    return ' | '.join(status + ' ' + str(counts[status]) for status in ledger.STATUSES if status in counts)


def render(rows: dict[str, dict], page: Path) -> str:
    populations: dict[str, list[dict]] = {}
    for row in rows.values():
        populations.setdefault(row.get('population', 'unknown'), []).append(row)
    body: list[str] = ['<p class="counts" id="total">' + html.escape(counts_line(list(rows.values()))) + '</p>']
    for name in sorted(populations):
        body.append('<h2>' + html.escape(name) + '</h2><p class="counts">' + html.escape(counts_line(populations[name])) + '</p>' + table(populations[name], page))
    return ('<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">'
            '<title>Adapt demo coverage</title><style>' + STYLE + '</style></head><body>' + ''.join(body) + '</body></html>\n')


def write(ledger_path: Path, out: Path) -> Path:
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(render(ledger.Ledger(ledger_path).rows(), out))
    return out


def main() -> None:
    parser: argparse.ArgumentParser = argparse.ArgumentParser(description='Write the clip coverage page of a footage ledger.')
    parser.add_argument('--ledger', type=Path, required=True)
    parser.add_argument('--out', type=Path, required=True)
    arguments: argparse.Namespace = parser.parse_args()
    print(write(arguments.ledger, arguments.out))


if __name__ == '__main__':
    main()
