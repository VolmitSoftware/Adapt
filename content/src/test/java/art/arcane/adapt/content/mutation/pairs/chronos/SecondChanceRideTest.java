package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosRecallHistory;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.entity.EntityMountEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Bukkit fires no move event for a passenger, so the rewind trail must follow a ride from the tick. */
class SecondChanceRideTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRideWithoutMoveEventsKeepsTheTrailAtTheRider() throws InterruptedException {
    bench.ability("chronos", "agility", AbilitySlot.THIRD, 1);
    SecondChance guard = GuardBench.learnGuard(bench);
    Loc start = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, start, start));
    FakeLiving horse = bench.world.add(new FakeLiving(Id.minecraft("horse"), start));
    horse.addPassenger(bench.player);
    bench.adapt.post(new EntityMountEvent(bench.player, horse));

    horse.moveTo(start.add(30D, 0D, 0D));
    bench.player.moveTo(start.add(30D, 0D, 0D));
    Thread.sleep(150L);
    guard.onTick();
    bench.advance(2);

    ChronosRecallHistory.Snapshot newest = guard.history.find(bench.player, 0L);
    assertThat(newest).isNotNull();
    assertThat(newest.x()).isCloseTo(start.x() + 30D, within(1.0E-9D));
  }
}
