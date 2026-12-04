package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillEnchanting;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Enchanting, first ability: Roadworn Runes raises a boot enchantment past its cap. */
class RoadwornRunesTest {
  private static final Id FEATHER_FALLING = Id.minecraft("feather_falling");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sprintingFourThousandBlocksRaisesFeatherFallingPastItsCap() {
    learn(1);
    boots();

    sprint(4000);

    assertThat(bench.player.inventory().armor(EquipmentSlot.FEET).enchantmentLevel(FEATHER_FALLING)).isEqualTo(5);
  }

  @Test
  void aShortRunLeavesTheBootsAlone() {
    learn(3);
    boots();

    sprint(1000);

    assertThat(bench.player.inventory().armor(EquipmentSlot.FEET).enchantmentLevel(FEATHER_FALLING)).isEqualTo(4);
  }

  @Test
  void bootsWithNothingItCanRaiseStoreNoCharge() {
    learn(1);
    FakeItem boots = FakeItem.of("diamond_boots");
    boots.setEnchantment(Id.minecraft("unbreaking"), 3);
    bench.player.inventory().setArmor(EquipmentSlot.FEET, boots);
    sprint(4000);
    ItemRef worn = bench.player.inventory().armor(EquipmentSlot.FEET);
    worn.setEnchantment(FEATHER_FALLING, 4);
    bench.player.inventory().setArmor(EquipmentSlot.FEET, worn);

    sprint(200);

    assertThat(bench.player.inventory().armor(EquipmentSlot.FEET).enchantmentLevel(FEATHER_FALLING)).isEqualTo(4);
  }

  private void boots() {
    FakeItem boots = FakeItem.of("diamond_boots");
    boots.setEnchantment(FEATHER_FALLING, 4);
    bench.player.inventory().setArmor(EquipmentSlot.FEET, boots);
  }

  private void sprint(int blocks) {
    bench.player.setSprinting(true);
    for (int step = 0; step < blocks / 2; step++) {
      Loc from = bench.player.location();
      Loc to = from.add(0D, 0D, 2D);
      bench.player.moveTo(to);
      bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
    }
  }

  private void learn(int level) {
    bench.ability("agility", "enchanting", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
