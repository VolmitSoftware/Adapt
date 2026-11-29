import json
from dataclasses import asdict, dataclass, field
from pathlib import Path

PLAYER_EYE_HEIGHT: float = 1.62
START_TICK: int = 10
TICKS_PER_SECOND: float = 20.0


@dataclass(frozen=True)
class Take:
    id: str
    skill: str
    set: str
    level: int
    replay: str
    start_tick: int
    stop_tick: int
    evidence_ok: bool
    evidence_detail: str
    takes: int
    camera: dict
    actor_uuid: str
    status: str
    visual: str = ''
    pov_capture: bool = False
    min_golem_distance: float | None = None
    min_golem_time: float | None = None
    assertion_ok: bool | None = None
    assertion_lines: list[str] = field(default_factory=list)
    marks: dict[str, int] = field(default_factory=dict)
    capture_fps: float = 0.0


def file_stem(identifier: str) -> str:
    """A take id as one file name: namespaced ids such as adapt:agility/air_dash keep no colon or slash."""
    return identifier.replace(':', '_').replace('/', '_')


def live_pov_path(output: Path, identifier: str) -> Path:
    return output / 'intermediate' / (file_stem(identifier) + '-pov-live.mp4')


def load(path: Path) -> dict[str, Take]:
    if not path.is_file():
        return {}
    raw: dict = json.loads(path.read_text())
    return {identifier: Take(**body) for identifier, body in raw.items()}


def save(path: Path, takes: dict[str, Take]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps({identifier: asdict(take) for identifier, take in takes.items()}, indent=2, sort_keys=True) + '\n')
