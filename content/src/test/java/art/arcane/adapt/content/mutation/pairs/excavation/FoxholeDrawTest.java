package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.testkit.FakeUseTimes;
import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class FoxholeDrawTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillRanged.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
    Ground.column(bench, 0, 0, 60, 55, "dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "ranged", AbilitySlot.THIRD, level, Map.of());
    Ground.landshaper(bench);
    if (level > 0) {
      assertThat(bench.handler("excavation", "ranged", AbilitySlot.THIRD, FoxholeDraw.class)).isNotNull();
    }
  }

  private void toBottom() {
    bench.player.teleport(new Loc(bench.world, 0.5D, 55D, 0.5D), TeleportCause.PLUGIN);
  }

  @Test
  void aWallThatBlocksTheShotIsNotALowBank() {
    learn(3);
    bench.player.setSneaking(true);
    bench.player.setOnGround(true);
    bench.world.set(0, SignatureBench.Y, 1, "dirt");
    bench.world.set(0, SignatureBench.Y + 1, 1, "stone");
    assertThat(shoot().velocity().length()).isEqualTo(1D);
  }

  @Test
  void aDirtBankProvidesCoverWithoutAPreparedShaft() {
    learn(3);
    bench.player.setSneaking(true);
    bench.player.setOnGround(true);
    bench.world.set(0, SignatureBench.Y, 1, "dirt");
    assertThat(shoot().velocity().length()).isCloseTo(2.1D, within(1.0E-9D));
  }

  @Test
  void aQuickShotFromTheShaftIsToppedUpTowardAFullDraw() {
    learn(1);
    Ground.sink(bench);
    toBottom();

    assertThat(shoot().velocity().length()).isCloseTo(1.5D, within(1.0E-9D));
  }

  @Test
  void theTopLevelTopsUpMore() {
    learn(3);
    Ground.sink(bench);
    toBottom();

    assertThat(shoot().velocity().length()).isCloseTo(2.1D, within(1.0E-9D));
  }

  @Test
  void aShotFromOutsideIsUntouched() {
    learn(3);
    Ground.sink(bench);
    bench.player.teleport(new Loc(bench.world, 9.5D, 61D, 9.5D), TeleportCause.PLUGIN);

    assertThat(shoot().velocity().length()).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void drawingOnABlockWhoseUseIsDeniedInTheShaftSpeedsTheDraw() {
    learn(1);
    Ground.sink(bench);
    toBottom();
    bench.player.holding(FakeItem.of("bow"));

    try (FakeUseTimes useTimes = FakeUseTimes.install()) {
      bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DEFAULT));

      assertThat(useTimes.scaled()).containsExactly(Id.minecraft("bow"));
    }
  }

  @Test
  void aDrawWhoseItemUseIsDeniedInTheShaftLeavesTheDrawAlone() {
    learn(1);
    Ground.sink(bench);
    toBottom();
    bench.player.holding(FakeItem.of("bow"));

    try (FakeUseTimes useTimes = FakeUseTimes.install()) {
      bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DENY));

      assertThat(useTimes.scaled()).isEmpty();
    }
  }

  private art.arcane.adapt.testkit.FakeProjectile shoot() {
    art.arcane.adapt.testkit.FakeProjectile arrow = bench.world.add(new art.arcane.adapt.testkit.FakeProjectile(
        Id.minecraft("arrow"), bench.player.location()));
    arrow.setVelocity(new art.arcane.adapt.platform.value.Vec3(0D, 0D, 1D));
    bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityShootBowEvent(bench.player, FakeItem.of("bow"),
        FakeItem.of("arrow"), arrow, art.arcane.adapt.platform.entity.Hand.MAIN_HAND, 0.3F, true));
    return arrow;
  }
}
