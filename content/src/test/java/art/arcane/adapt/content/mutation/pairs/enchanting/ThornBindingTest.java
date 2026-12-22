package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading TragOul, third ability: Thorn Binding adds to armor Thorns and spares its wear. */
class ThornBindingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void threeThornsLevelsDealTwoAndAQuarterAtTheFirstLevelAndSpareTheWear() {
    bench.ability("enchanting", "tragoul", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "tragoul", AbilitySlot.THIRD, ThornBinding.class)).isNotNull();
    ItemRef chest = FakeItem.tool("iron_chestplate", 240).enchant("thorns", 3);
    bench.player.setEquipment(EquipmentSlot.CHEST, chest);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);

    Moves.hit(bench, zombie, bench.player, 3D);

    assertThat(zombie.damageTaken()).isCloseTo(2.25D, within(1.0E-9D));
    assertThat(bench.adapt.post(new PlayerItemDamageEvent(bench.player, chest, 3, 3)).damage()).isEqualTo(1);
  }

  @Test
  void theTopLevelDealsOneAndThreeQuartersPerThornsLevel() {
    bench.ability("enchanting", "tragoul", AbilitySlot.THIRD, 3);
    bench.player.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240).enchant("thorns", 3));
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);

    Moves.hit(bench, zombie, bench.player, 3D);

    assertThat(zombie.damageTaken()).isCloseTo(5.25D, within(1.0E-9D));
  }

  @Test
  void armorWithoutThornsDoesNothing() {
    bench.ability("enchanting", "tragoul", AbilitySlot.THIRD, 3);
    bench.player.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240));
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);

    Moves.hit(bench, zombie, bench.player, 3D);

    assertThat(zombie.damageTaken()).isZero();
  }
}
