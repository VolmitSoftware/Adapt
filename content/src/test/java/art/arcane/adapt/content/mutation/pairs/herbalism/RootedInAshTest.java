package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismRootedFooting;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillNether;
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

/** Herbalism leading Nether, third ability: Rooted in Ash softens falls on soul ground for less food. */
class RootedInAshTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFallOnSoulSoilIsSoftenedForFood() {
    learn(1);

    EntityDamageEvent fall = fallOn("soul_soil");

    assertThat(fall.damage()).isLessThan(10D);
    assertThat(bench.player.foodLevel()).isLessThan(20);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelCostsLessFoodThanTheFirst() {
    learn(1);
    fallOn("crimson_nylium");
    int firstCost = 20 - bench.player.foodLevel();
    bench.player.setFoodLevel(20);
    bench.kit.learn("herbalism", "nether", AbilitySlot.THIRD, 3);

    fallOn("crimson_nylium");

    assertThat(20 - bench.player.foodLevel()).isPositive().isLessThan(firstCost);
  }

  @Test
  void aFallOnSoulSandIsSoftenedThoughTheBlockIsShort() {
    learn(1);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("stone"));
    bench.world.set(new BlockPos(0, SignatureBench.Y, 0), FakeBlockState.of("soul_sand"));
    bench.player.moveTo(bench.player.location().add(0D, 0.875D, 0D));

    EntityDamageEvent fall = bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"),
        10D, FinalDamage.IDENTITY));

    assertThat(fall.damage()).as("feet rest inside the soul sand cell").isLessThan(10D);
  }

  @Test
  void aFallOnStoneIsLeftToRootedFooting() {
    learn(3);

    assertThat(fallOn("stone").damage()).isEqualTo(10D);
    assertThat(bench.player.foodLevel()).isEqualTo(20);
  }

  private void learn(int level) {
    bench.ability("herbalism", "nether", AbilitySlot.THIRD, level);
    assertThat(bench.handler("herbalism", "nether", AbilitySlot.THIRD, RootedInAsh.class)).isNotNull();
    learnFooting();
  }

  private void learnFooting() {
    bench.profile.getData().getSkillLine("herbalism")
        .setAdaptation(bench.kit.registry().getAdaptation(HerbalismRootedFooting.ID), 1);
    bench.player.setFoodLevel(20);
  }

  private EntityDamageEvent fallOn(String ground) {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of(ground));
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 10D,
        FinalDamage.IDENTITY));
  }
}
