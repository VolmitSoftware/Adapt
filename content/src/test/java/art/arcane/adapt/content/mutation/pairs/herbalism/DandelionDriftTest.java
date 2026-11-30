package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Chronos, third ability: Dandelion Drift slows a sneaking fall for food. */
class DandelionDriftTest {
  private static final Id SLOW_FALLING = Id.minecraft("slow_falling");

  @TempDir
  Path data;

  private SignatureBench bench;
  private DandelionDrift drift;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakingWhileFallingWithAFlowerDriftsAndPaysFoodForTheHeight() {
    learn(1);
    fallWithFlower();

    drift.onTick();
    assertThat(bench.player.hasEffect(SLOW_FALLING)).isTrue();
    bench.player.moveTo(new Loc(bench.world, 0.5D, 75D, 0.5D));
    drift.onTick();


    assertThat(bench.player.foodLevel()).isEqualTo(18);
    assertThat(bench.player.hasEffect(SLOW_FALLING)).isTrue();
  }

  @Test
  void theTopLevelDriftsTenBlocksPerFood() {
    learn(3);
    fallWithFlower();

    drift.onTick();
    bench.player.moveTo(new Loc(bench.world, 0.5D, 75D, 0.5D));
    drift.onTick();

    assertThat(bench.player.foodLevel()).isEqualTo(19);
  }

  @Test
  void noFlowerOrNoSneakMeansNoDrift() {
    learn(3);
    fallWithFlower();
    bench.player.holding(new FakeItem(Id.minecraft("stick"), 1));
    drift.onTick();
    assertThat(bench.player.hasEffect(SLOW_FALLING)).isFalse();

    bench.player.holding(new FakeItem(Id.minecraft("dandelion"), 1));
    bench.player.setSneaking(false);
    drift.onTick();

    assertThat(bench.player.hasEffect(SLOW_FALLING)).isFalse();
  }

  private void learn(int level) {
    bench.ability("herbalism", "chronos", AbilitySlot.THIRD, level);
    drift = bench.handler("herbalism", "chronos", AbilitySlot.THIRD, DandelionDrift.class);
  }

  private void fallWithFlower() {
    bench.player.moveTo(new Loc(bench.world, 0.5D, 90D, 0.5D));
    bench.player.setOnGround(false);
    bench.player.setVelocity(new Vec3(0D, -0.5D, 0D));
    bench.player.setSneaking(true);
    bench.player.setFoodLevel(20);
    bench.player.holding(new FakeItem(Id.minecraft("dandelion"), 1));
  }
}
