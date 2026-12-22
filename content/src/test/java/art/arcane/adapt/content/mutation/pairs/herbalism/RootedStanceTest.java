package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismRootedFooting;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Swords, third ability: Rooted Stance resists knockback on soil with a sword. */
class RootedStanceTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillSwords.class));
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("grass_block"));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstLevelTakesThirtyPercentOfTheKnockback() {
    learn(1);
    assertThat(bench.handler("herbalism", "swords", AbilitySlot.THIRD, RootedStance.class)).isNotNull();

    assertThat(knock().x()).isCloseTo(0.7D, within(1.0E-9D));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelTakesThreeQuarters() {
    learn(3);

    assertThat(knock().x()).isCloseTo(0.25D, within(1.0E-9D));
  }

  @Test
  void stoneOrAnEmptyHandKeepsTheWholeKnockback() {
    learn(3);
    bench.player.holding(new FakeItem(art.arcane.adapt.platform.value.Id.minecraft("stick"), 1));
    assertThat(knock().x()).isEqualTo(1D);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("stone"));

    assertThat(knock().x()).isEqualTo(1D);
  }

  private void learn(int level) {
    bench.ability("herbalism", "swords", AbilitySlot.THIRD, level);
    bench.profile.getData().getSkillLine("herbalism")
        .setAdaptation(bench.kit.registry().getAdaptation(HerbalismRootedFooting.ID), 1);
  }

  private Vec3 knock() {
    return bench.adapt.post(new EntityKnockbackEvent(bench.player, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(1D, 0D, 0D))).knockback();
  }
}
