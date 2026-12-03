package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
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

/** Axes leading Unarmed, first ability: Haft Shove shoves cleaved mobs and disarms the main target. */
class HaftShoveTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillUnarmed.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aCleavedMobIsShovedAway() {
    axes.bench.ability("axes", "unarmed", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving primary = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    FakeLiving side = MutationKit.zombie(axes.bench.world, 1.2D, 61D, 2.8D);

    axes.bench.kit.hit(axes.bench.player, primary, 2D, false);

    assertThat(side.velocity().z()).isPositive();
    assertThat(side.velocity().y()).isPositive();
  }

  @Test
  void theMainTargetCanDropItsWeapon() {
    axes.bench.ability("axes", "unarmed", AbilitySlot.FIRST, 3);
    axes.bench.handler("axes", "unarmed", AbilitySlot.FIRST, HaftShove.class).getConfig().disarmChanceByLevel =
        new double[]{1D, 1D, 1D};
    AxesMob skeleton = AxesMob.animal(axes.bench.platform, Id.minecraft("skeleton"), 0.5D, 2.5D);
    skeleton.trait(EntityTrait.MONSTER);
    skeleton.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("bow"));
    skeleton.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);

    axes.bench.kit.hit(axes.bench.player, skeleton, 2D, false);

    assertThat(skeleton.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    assertThat(axes.bench.count(Id.minecraft("bow"))).isEqualTo(1);
  }

  @Test
  void aShovedWeaponDropsOnlyAtTheMobsDropChance() {
    axes.bench.ability("axes", "unarmed", AbilitySlot.FIRST, 3);
    axes.bench.handler("axes", "unarmed", AbilitySlot.FIRST, HaftShove.class).getConfig().disarmChanceByLevel =
        new double[]{1D, 1D, 1D};
    AxesMob skeleton = AxesMob.animal(axes.bench.platform, Id.minecraft("skeleton"), 0.5D, 2.5D);
    skeleton.trait(EntityTrait.MONSTER);
    skeleton.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("bow"));
    skeleton.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, Float.MIN_VALUE);

    axes.bench.kit.hit(axes.bench.player, skeleton, 2D, false);
    axes.bench.advance(45);

    assertThat(skeleton.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    assertThat(axes.bench.count(Id.minecraft("bow"))).isZero();
  }

  @Test
  void withoutTheAbilityNothingIsShoved() {
    axes.bench.kit.mutate("axes", "unarmed");
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving primary = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    FakeLiving side = MutationKit.zombie(axes.bench.world, 1.2D, 61D, 2.8D);

    axes.bench.kit.hit(axes.bench.player, primary, 2D, false);

    assertThat(side.velocity().y()).isZero();
  }
}
