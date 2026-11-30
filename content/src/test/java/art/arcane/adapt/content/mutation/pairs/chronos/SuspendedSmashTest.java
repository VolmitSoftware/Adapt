package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Kinetics, first ability: Suspended Smash keeps a mace its fall through a drift. */
class SuspendedSmashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theSmashKeepsHalfTheHeightAtTheFirstLevel() {
    bench.ability("chronos", "kinetics", AbilitySlot.FIRST, 1);
    WatchBench.learnPocketWatch(bench);
    bench.player.holding(FakeItem.tool("mace", 500));
    bench.player.setOnGround(false);
    bench.player.setFallDistance(10F);
    move();
    WatchBench.drift(bench);
    move();
    bench.player.setFallDistance(0F);

    double damage = bench.kit.hit(bench.player, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D), 5D,
        false).damage();

    assertThat(damage).isCloseTo(5D + SuspendedSmash.smash(5D), within(1.0E-6D));
  }

  @Test
  void aMaceThatNeverDriftedHitsPlain() {
    bench.ability("chronos", "kinetics", AbilitySlot.FIRST, 3);
    WatchBench.learnPocketWatch(bench);
    bench.player.holding(FakeItem.tool("mace", 500));
    bench.player.setOnGround(false);
    bench.player.setFallDistance(10F);
    move();

    assertThat(bench.kit.hit(bench.player, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D), 5D,
        false).damage()).isEqualTo(5D);
  }

  private void move() {
    Loc here = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, here, here));
  }
}
