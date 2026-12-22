import sys
import unittest
from pathlib import Path
from unittest import mock

ROOT: Path = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'client'))
import record_phase


class Clock:
    """A client clock that moves `per_read` ticks on every state read, like a busy host where a round trip costs ticks."""

    def __init__(self, tick: int, per_read: int) -> None:
        self.tick: int = tick
        self.per_read: int = per_read

    def state(self) -> dict:
        self.tick += self.per_read
        return {'ticks': self.tick}


class WaitClockTest(unittest.TestCase):
    def setUp(self) -> None:
        patcher = mock.patch.object(record_phase.time, 'sleep')
        patcher.start()
        self.addCleanup(patcher.stop)

    def test_wait_ticks_consecutive_waits_keep_absolute_schedule(self) -> None:
        clock: Clock = Clock(100, 1)
        wait = record_phase.wait_ticks_factory(clock)
        wait(10)
        first: int = clock.tick
        # Beat commands between the waits cost four ticks; the next wait absorbs them.
        clock.tick += 4
        wait(10)
        self.assertLessEqual(clock.tick - first, 11)

    def test_wait_ticks_long_gap_restarts_from_now(self) -> None:
        clock: Clock = Clock(100, 1)
        wait = record_phase.wait_ticks_factory(clock)
        wait(5)
        clock.tick += 40
        before: int = clock.tick
        wait(8)
        self.assertGreaterEqual(clock.tick - before, 8)

    def test_wait_ticks_on_tick_called_once_per_tick(self) -> None:
        clock: Clock = Clock(0, 0)
        seen: list[int] = []
        reads: list[int] = []

        def advance() -> dict:
            reads.append(1)
            clock.tick += 1 if len(reads) % 3 == 0 else 0
            return {'ticks': clock.tick}

        clock.state = advance
        wait = record_phase.wait_ticks_factory(clock, on_tick=seen.append)
        wait(6)
        self.assertEqual(len(seen), len(set(seen)))

    def test_a_slow_on_tick_does_not_carry_a_wait_far_past_its_end(self) -> None:
        # The gates' projection samples cost several round trips; the wait checks its end again after each one.
        clock: Clock = Clock(100, 1)

        def sample(tick: int) -> None:
            clock.tick += 8

        wait = record_phase.wait_ticks_factory(clock, on_tick=sample)
        wait(5)
        self.assertLessEqual(clock.tick, 110)

    def test_a_short_wait_skips_a_sample_that_would_end_past_it(self) -> None:
        # A sample costing 8 ticks taken 3 ticks before the end used to carry every short idle 5 to 8 ticks long.
        clock: Clock = Clock(100, 1)
        samples: list[int] = []

        def sample(tick: int) -> None:
            samples.append(tick)
            clock.tick += 8

        wait = record_phase.wait_ticks_factory(clock, on_tick=sample)
        wait(12)
        # A mark's reads between the two waits.
        clock.tick += 10
        start: int = clock.tick
        wait(3)
        self.assertLessEqual(clock.tick - start, 5)

    def test_short_waits_in_a_row_still_sample_now_and_then(self) -> None:
        clock: Clock = Clock(100, 1)
        samples: list[int] = []

        def sample(tick: int) -> None:
            samples.append(tick)
            clock.tick += 8

        wait = record_phase.wait_ticks_factory(clock, on_tick=sample)
        for _ in range(16):
            wait(3)
        self.assertGreaterEqual(len(samples), 3)

    def test_a_mark_that_read_its_assertions_comes_out_of_the_next_wait(self) -> None:
        # A mark reads its assertions and projections between two waits: 7 to 13 ticks on a loaded host.
        clock: Clock = Clock(100, 1)
        wait = record_phase.wait_ticks_factory(clock)
        wait(6)
        first: int = clock.tick
        clock.tick += 12
        wait.catch_up(8)
        self.assertLessEqual(clock.tick - first, 14)

    def test_a_plain_wait_after_a_long_gap_still_lasts_its_ticks(self) -> None:
        # Motion waits (a turn, a pointer glide) must last their real ticks, so only `catch_up` reaches back that far.
        clock: Clock = Clock(100, 1)
        wait = record_phase.wait_ticks_factory(clock)
        wait(6)
        clock.tick += 12
        before: int = clock.tick
        wait(8)
        self.assertGreaterEqual(clock.tick - before, 8)

    def test_wait_until_reaches_absolute_tick(self) -> None:
        clock: Clock = Clock(100, 1)
        wait = record_phase.wait_ticks_factory(clock)
        wait.until(130)
        self.assertGreaterEqual(clock.tick, 130)
        self.assertLessEqual(clock.tick, 131)


if __name__ == '__main__':
    unittest.main()
