package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Enchanting, first ability: Cursed Communion adds drain and Thorns per worn curse. */
class CursedCommunionTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillEnchanting.class, "enchanting");
  }

  @AfterEach
  void stop() {
    hits.close();
  }


  @Test
  void twoCursesAddDrainAndThornsAtTheFirstLevel() {
    hits.learn(AbilitySlot.FIRST, 1);
    hits.tide(1);
    curse(EquipmentSlot.HEAD);
    curse(EquipmentSlot.CHEST);
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(4D + (1D * 0.2D * 2D) + (0.5D * 2D), within(1.0E-9D));
  }

  @Test
  void theCurseDrainAndThornsLandThroughTheHurtCooldown() {
    hits.learn(AbilitySlot.FIRST, 1);
    hits.tide(1);
    curse(EquipmentSlot.HEAD);
    curse(EquipmentSlot.CHEST);
    FakeLiving attacker = hits.guardedZombie(2.5D);

    hits.struck(attacker, 6D);

    // Crimson Tide's own drain lands inside the cooldown its Thorns started, so only its 3 Thorns count here.
    assertThat(attacker.damageTaken()).isCloseTo(3D + (1D * 0.2D * 2D) + (0.5D * 2D), within(1.0E-9D));
  }

  @Test
  void theTopLevelAddsMorePerCurse() {
    hits.learn(AbilitySlot.FIRST, 3);
    hits.tide(1);
    curse(EquipmentSlot.FEET);
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(4D + 0.5D + 1D, within(1.0E-9D));
  }

  @Test
  void cleanArmorAddsNothing() {
    hits.learn(AbilitySlot.FIRST, 3);
    hits.tide(1);
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  private void curse(EquipmentSlot slot) {
    ItemRef piece = FakeItem.of("iron_helmet");
    piece.setEnchantment(Id.minecraft("binding_curse"), 1);
    hits.bench.player.inventory().setArmor(slot, piece);
  }
}
