from dataclasses import dataclass

import assertions


@dataclass(frozen=True)
class EvidenceResult:
    ok: bool
    sound_found: bool
    particle_found: bool
    outcome_found: bool
    detail: str


def resource_id(name: str) -> str:
    return name if ':' in name else 'minecraft:' + name


def named(event: dict, kind: str, expected: str) -> bool:
    return event.get('type') == kind and resource_id(str(event.get('name', ''))) == resource_id(expected)


def check(events: list[dict], start_tick: int, stop_tick: int, sound: str | None, particle: str | None, visual: str | None, checks: tuple[dict, ...]) -> EvidenceResult:
    """Sound and particle evidence inside the window, plus at least one outcome assertion; `visual` text alone proves nothing."""
    outcome_found: bool = any(assertions.outcome(assertion) for assertion in checks)
    missing: str = '' if outcome_found else ' no outcome assertion'
    if visual and sound is None and particle is None:
        return EvidenceResult(ok=outcome_found, sound_found=True, particle_found=True, outcome_found=outcome_found, detail='visual-only: ' + visual + missing)
    sound_found: bool = sound is None
    particle_found: bool = particle is None
    for event in events:
        tick: int = int(event.get('tick', -1))
        if tick < start_tick or tick > stop_tick:
            continue
        if sound is not None and named(event, 'sound', sound):
            sound_found = True
        if particle is not None and named(event, 'particle', particle) and bool(event.get('rendered')):
            particle_found = True
    detail: str = 'sound=' + side(sound, sound_found) + ' particle=' + side(particle, particle_found) + missing
    return EvidenceResult(ok=sound_found and particle_found and outcome_found, sound_found=sound_found, particle_found=particle_found,
                          outcome_found=outcome_found, detail=detail)


def side(expected: str | None, found: bool) -> str:
    return 'n/a' if expected is None else str(found)
