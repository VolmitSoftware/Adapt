package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Unarmed, second ability: Thorny Knuckles adds armor Thorns to punches. */
class ThornyKnucklesTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void theFirstLevelAddsOneThornsLevel() {
    bench.ability("enchanting", "unarmed", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "unarmed", AbilitySlot.SECOND, ThornyKnuckles.class)).isNotNull();
    wearThorns(3);

    assertThat(punch()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void theTopLevelAddsUpToThree() {
    bench.ability("enchanting", "unarmed", AbilitySlot.SECOND, 3);
    wearThorns(3);

    assertThat(punch()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void aSwordHitTakesNoThorns() {
    bench.ability("enchanting", "unarmed", AbilitySlot.SECOND, 3);
    wearThorns(3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(punch()).isCloseTo(2D, within(1.0E-9D));
  }

  private void wearThorns(int level) {
    bench.player.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240).enchant("thorns", level));
  }

  private double punch() {
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    return Moves.hit(bench, bench.player, zombie, 2D).damage();
  }
}
