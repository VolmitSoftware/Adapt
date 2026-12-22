"""Synthetic per-frame view velocities for the clip motion checks, in 1080p estimator pixels per frame.

`human_view` follows the version 2 motion model (CONTRACT.md sections 1 and 6): turns timed by a Fitts law with seeded
variance, an asymmetric speed profile, a first movement that lands at 90 to 106 percent, zero to two smaller and slower
corrections after a reaction gap, unsynchronised yaw and pitch, true holds broken by micro-corrections, all evaluated per
frame and quantised to mouse counts. `tick_view` plays the same plan the way the pilot bridge did: one float rotation
per 20 Hz tick and linear interpolation between them.
"""
import math
import random
import subprocess
from pathlib import Path

import motion_metrics

FPS: int = 60
COUNT_DEG: float = 0.15


def profile(fraction: float, peak: float) -> float:
    """Share of a movement done at `fraction` of its time, for a speed bell s^a (1-s)^b peaking at `peak`."""
    if fraction <= 0.0:
        return 0.0
    if fraction >= 1.0:
        return 1.0
    a: float = 2.0
    b: float = a * (1.0 - peak) / peak
    steps: int = 64
    total: float = 0.0
    done: float = 0.0
    for index in range(steps):
        s: float = (index + 0.5) / steps
        value: float = s ** a * (1.0 - s) ** b
        total += value
        if s <= fraction:
            done += value
    return done / total


class Plan:
    """A continuous view path: a list of movements (start s, duration s, yaw deg, pitch deg, peak, pitch stretch, bow)."""

    def __init__(self) -> None:
        self.moves: list[tuple[float, float, float, float, float, float, float]] = []

    def add(self, start: float, duration: float, yaw: float, pitch: float, peak: float, stretch: float, bow: float) -> None:
        self.moves.append((start, duration, yaw, pitch, peak, stretch, bow))

    def at(self, time: float) -> tuple[float, float]:
        yaw: float = 0.0
        pitch: float = 0.0
        for start, duration, d_yaw, d_pitch, peak, stretch, bow in self.moves:
            if time <= start:
                continue
            share: float = profile((time - start) / duration, peak)
            pitch_share: float = profile((time - start) / (duration * stretch), peak)
            yaw += d_yaw * share
            pitch += d_pitch * pitch_share + bow * math.sin(math.pi * min(1.0, (time - start) / duration))
        return yaw, pitch


def fitts_seconds(amplitude: float, rng: random.Random) -> float:
    bits: float = math.log2(1.0 + amplitude / 2.0)
    return (0.2 + 0.05 * (bits - 1.0)) * rng.uniform(0.85, 1.15)


def turn(plan: Plan, time: float, amplitude: float, rng: random.Random) -> float:
    """One turn with its corrections; returns the time the last movement ends."""
    heading: float = rng.uniform(0.0, 2.0 * math.pi)
    yaw: float = amplitude * math.cos(heading)
    pitch: float = amplitude * math.sin(heading) * 0.5
    duration: float = fitts_seconds(amplitude, rng)
    landing: float = rng.uniform(0.90, 1.06)
    plan.add(time, duration, yaw * landing, pitch * landing, rng.uniform(0.30, 0.45), rng.uniform(0.8, 1.25), amplitude * rng.uniform(-0.03, 0.03))
    end: float = time + duration * 1.25
    error: float = 1.0 - landing
    for _ in range(rng.randint(0, 2)):
        gap: float = rng.uniform(0.08, 0.2)
        share: float = error * rng.uniform(0.7, 1.0)
        # A correction under 0.3 deg (the bridge's smallest micro-correction) is not made.
        if abs(share) * math.hypot(yaw, pitch) < 0.3:
            break
        end += gap
        size: float = abs(share) * amplitude
        correction: float = max(fitts_seconds(size, rng), 0.12) * rng.uniform(1.0, 1.3)
        plan.add(end, correction, yaw * share, pitch * share, rng.uniform(0.30, 0.45), rng.uniform(0.8, 1.2), 0.0)
        end += correction * 1.2
        error -= share
    return end


def human_plan(seed: int, seconds: float = 7.0) -> Plan:
    """Turns and idle spells as the bridge's hand plays them: holds of 0.25 to 0.6 s ended by a 0.3 to 1.5 deg
    micro-correction, so no quarter second window stays under one or two counts for longer than 0.75 s."""
    rng: random.Random = random.Random(seed)
    plan: Plan = Plan()
    time: float = rng.uniform(0.15, 0.7)
    quiet: float = time
    while time < seconds:
        roll: float = rng.random()
        if roll < 0.45:
            time = turn(plan, time, math.exp(rng.uniform(math.log(3.0), math.log(110.0))), rng)
        elif roll < 0.6:
            time = turn(plan, time, rng.uniform(5.0, 20.0), rng)
        else:
            time += max(0.05, rng.uniform(0.25, 0.6) - quiet)
            size: float = rng.uniform(0.3, 1.5)
            angle: float = rng.uniform(0.0, 2.0 * math.pi)
            duration: float = rng.uniform(0.06, 0.16)
            plan.add(time, duration, size * math.cos(angle), size * math.sin(angle), rng.uniform(0.3, 0.45), 1.0, 0.0)
            time += duration
        quiet = rng.uniform(0.05, 0.3)
        time += quiet
    return plan


def velocities(positions: list[tuple[float, float]], seed: int, step: float) -> list[tuple[float, float]]:
    """Per-frame velocities from view positions, moved in whole steps of `step` degrees (0 for none), plus estimator noise."""
    rng: random.Random = random.Random(seed ^ 0x5EED)
    out: list[tuple[float, float]] = [(0.0, 0.0)]
    previous: tuple[float, float] = (0.0, 0.0)
    for yaw, pitch in positions[1:]:
        now: tuple[float, float] = (round(yaw / step) * step, round(pitch / step) * step) if step else (yaw, pitch)
        out.append(((now[0] - previous[0]) * motion_metrics.PX_PER_DEG + rng.gauss(0.0, 0.08),
                    (now[1] - previous[1]) * motion_metrics.PX_PER_DEG + rng.gauss(0.0, 0.08)))
        previous = now
    return out


def human_view(seed: int, seconds: float = 7.0) -> list[tuple[float, float]]:
    plan: Plan = human_plan(seed, seconds)
    frames: int = round(seconds * FPS)
    return velocities([plan.at(index / FPS) for index in range(frames)], seed, COUNT_DEG)


def tick_view(seed: int, seconds: float = 7.0) -> list[tuple[float, float]]:
    """The same plan set once per tick; frame k of a tick shows the linear blend k/3 of the way to the next tick."""
    plan: Plan = human_plan(seed, seconds)
    frames: int = round(seconds * FPS)
    per_tick: int = FPS // motion_metrics.TICK_RATE
    positions: list[tuple[float, float]] = []
    for index in range(frames):
        tick: int = (index - 1) // per_tick if index else 0
        share: float = ((index - 1) % per_tick + 1) / per_tick if index else 0.0
        before: tuple[float, float] = plan.at(tick / motion_metrics.TICK_RATE)
        after: tuple[float, float] = plan.at((tick + 1) / motion_metrics.TICK_RATE)
        positions.append((before[0] + (after[0] - before[0]) * share, before[1] + (after[1] - before[1]) * share))
    return velocities(positions, seed, 0.0)


TEXTURE: str = '120+80*sin((X-{o})/3.1)*cos((X-{o})/19.3)+40*sin((X-{o})/7.7)+20*sin(Y/6.1)'


def textured_pan(target: Path, offset: str, seconds: float = 2.0, fps: int = 60, size: str = '480x270') -> Path:
    """A clip of a non-repeating texture moved right by `offset` pixels, an ffmpeg expression in the frame number N."""
    graph: str = 'nullsrc=size=' + size + ':rate=' + str(fps) + ",format=yuv420p,geq=lum='" + TEXTURE.replace('{o}', '(' + offset + ')') + "':cb=128:cr=128"
    result: subprocess.CompletedProcess = subprocess.run(
        [str(motion_metrics.FFMPEG), '-y', '-v', 'error', '-f', 'lavfi', '-i', graph, '-t', str(seconds), '-c:v', 'libx264', '-preset', 'ultrafast',
         '-qp', '0', '-pix_fmt', 'yuv420p', str(target)], capture_output=True, text=True, check=False)
    if result.returncode != 0:
        raise RuntimeError(result.stderr)
    return target
