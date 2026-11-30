package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillCrafting;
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

/** Axes leading Crafting, first ability: Salvage Sunder knocks armor off a mob at the Sunder cap. */
class SalvageSunderTest {
  private static final Id CHESTPLATE = Id.minecraft("iron_chestplate");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillCrafting.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aHitAtTheSunderCapKnocksAPieceOffOntoTheGround() {
    axes.bench.ability("axes", "crafting", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    axes.bench.handler("axes", "crafting", AbilitySlot.FIRST, SalvageSunder.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};

    hit(AxesKit.sunderCap(axes.bench.player) + 1);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
    assertThat(axes.bench.count(CHESTPLATE)).isEqualTo(1);
  }

  @Test
  void hitsBelowTheCapLeaveTheArmorOn() {
    axes.bench.ability("axes", "crafting", AbilitySlot.FIRST, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    axes.bench.handler("axes", "crafting", AbilitySlot.FIRST, SalvageSunder.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};

    hit(AxesKit.sunderCap(axes.bench.player));

    assertThat(zombie.equipment(EquipmentSlot.CHEST).type()).isEqualTo(CHESTPLATE);
  }

  @Test
  void withoutTheAbilityTheArmorStays() {
    axes.bench.kit.mutate("axes", "crafting");
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    hit(6);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).type()).isEqualTo(CHESTPLATE);
  }

  private void hit(int times) {
    for (int i = 0; i < times; i++) {
      axes.bench.kit.hit(axes.bench.player, zombie, 4D, false);
    }
  }
}
