package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.testkit.FakeUseTimes;
import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Ranged, second ability: Hanging Draw fills out short draws while drifting. */
class HangingDrawTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHalfDrawLeavesAQuarterFasterWhileDrifting() {
    bench.ability("chronos", "ranged", AbilitySlot.SECOND, 1);
    WatchBench.drift(bench);

    assertThat(shoot(0.5F).velocity().x()).isCloseTo(1.25D, within(1.0E-6D));
  }

  @Test
  void aShotNeverBeatsAFullDraw() {
    bench.ability("chronos", "ranged", AbilitySlot.SECOND, 3);
    WatchBench.drift(bench);

    assertThat(shoot(0.9F).velocity().x()).isCloseTo(1D / 0.9D, within(1.0E-6D));
  }

  @Test
  void onTheGroundTheDrawIsPlain() {
    bench.ability("chronos", "ranged", AbilitySlot.SECOND, 3);
    WatchBench.drift(bench);
    bench.player.setOnGround(true);

    assertThat(shoot(0.5F).velocity().x()).isEqualTo(1D);
  }

  @Test
  void drawingOnABlockWhoseUseIsDeniedWhileDriftingSpeedsTheDraw() {
    bench.ability("chronos", "ranged", AbilitySlot.SECOND, 1);
    WatchBench.drift(bench);
    bench.player.holding(FakeItem.of("bow"));

    try (FakeUseTimes useTimes = FakeUseTimes.install()) {
      bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DEFAULT));

      assertThat(useTimes.scaled()).containsExactly(Id.minecraft("bow"));
    }
  }

  @Test
  void aDrawWhoseItemUseIsDeniedWhileDriftingLeavesTheDrawAlone() {
    bench.ability("chronos", "ranged", AbilitySlot.SECOND, 1);
    WatchBench.drift(bench);
    bench.player.holding(FakeItem.of("bow"));

    try (FakeUseTimes useTimes = FakeUseTimes.install()) {
      bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DENY));

      assertThat(useTimes.scaled()).isEmpty();
    }
  }

  private FakeProjectile shoot(float force) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 0.5D, SignatureBench.Y + 1D, 0.5D)));
    arrow.setVelocity(new Vec3(1D, 0D, 0D));
    bench.adapt.post(new EntityShootBowEvent(bench.player, FakeItem.of("bow"), FakeItem.of("arrow"), arrow,
        Hand.MAIN_HAND, force, true));
    return arrow;
  }
}
