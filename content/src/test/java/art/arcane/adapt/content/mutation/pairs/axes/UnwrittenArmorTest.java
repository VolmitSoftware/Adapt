package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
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

/** Axes leading Enchanting, second ability: Unwritten Armor lets Sunder stacks cut through Protection. */
class UnwrittenArmorTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillEnchanting.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aSunderedTargetLosesOneProtectionLevelAtTheFirstLevel() {
    axes.bench.ability("axes", "enchanting", AbilitySlot.SECOND, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    protect(4);

    hit();
    hit();

    assertThat(hit()).isCloseTo(10D * 0.88D / 0.84D, within(1.0E-9D));
  }

  @Test
  void theTopLevelIgnoresAsManyLevelsAsThereAreStacks() {
    axes.bench.ability("axes", "enchanting", AbilitySlot.SECOND, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    protect(4);

    hit();
    hit();
    hit();

    assertThat(hit()).isCloseTo(10D * 0.96D / 0.84D, within(1.0E-9D));
  }

  @Test
  void plainArmorIsNotTouched() {
    axes.bench.ability("axes", "enchanting", AbilitySlot.SECOND, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));

    hit();

    assertThat(hit()).isEqualTo(10D);
  }

  private void protect(int level) {
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate").enchant("protection", level));
  }

  private double hit() {
    return axes.bench.kit.hit(axes.bench.player, zombie, 10D, false).damage();
  }
}
