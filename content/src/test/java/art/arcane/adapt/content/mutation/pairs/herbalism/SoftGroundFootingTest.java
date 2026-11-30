package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Excavation, third ability: Soft Ground Footing softens falls on sand and saves food. */
class SoftGroundFootingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillExcavation.class));
    bench.player.setFoodLevel(20);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFallOnSandIsSoftenedForFood() {
    learn(1);

    EntityDamageEvent fall = fallOn("sand");

    assertThat(fall.damage()).isLessThan(10D);
    assertThat(bench.player.foodLevel()).isLessThan(20);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aFallOnGrassCostsLessFoodThanRootedFootingAlone() {
    bench.kit.mutate("herbalism", "excavation");
    fallOn("grass_block");
    int alone = 20 - bench.player.foodLevel();
    bench.player.setFoodLevel(20);
    bench.kit.learn("herbalism", "excavation", AbilitySlot.THIRD, 3);

    fallOn("grass_block");

    assertThat(20 - bench.player.foodLevel()).isPositive().isLessThan(alone);
  }

  @Test
  void stoneStaysUnsoftened() {
    learn(3);

    assertThat(fallOn("stone").damage()).isEqualTo(10D);
  }

  private void learn(int level) {
    bench.ability("herbalism", "excavation", AbilitySlot.THIRD, level);
    assertThat(bench.handler("herbalism", "excavation", AbilitySlot.THIRD, SoftGroundFooting.class)).isNotNull();
  }

  private EntityDamageEvent fallOn(String ground) {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of(ground));
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 10D,
        FinalDamage.IDENTITY));
  }
}
