package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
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

/** Agility leading Enchanting, second ability: Studied Roll mends enchanted boots on a long roll. */
class StudiedRollTest {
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
  void aLongRollMendsEnchantedBoots() {
    learn(1);
    boots();

    AgilityParents.fall(bench, 12F);

    assertThat(bench.player.inventory().armor(EquipmentSlot.FEET).damage()).isEqualTo(40);
  }

  @Test
  void aTenBlockRollAtUntouchableOneMendsThem() {
    learn(1);
    boots();

    AgilityParents.fall(bench, 10F);

    assertThat(bench.player.inventory().armor(EquipmentSlot.FEET).damage()).isEqualTo(40);
  }

  @Test
  void aShortRollLeavesThemWorn() {
    learn(3);
    boots();

    AgilityParents.fall(bench, 6F);

    assertThat(bench.player.inventory().armor(EquipmentSlot.FEET).damage()).isEqualTo(50);
  }

  private void boots() {
    FakeItem boots = FakeItem.tool("diamond_boots", 429);
    boots.setDamage(50);
    boots.setEnchantment(Id.minecraft("unbreaking"), 1);
    bench.player.inventory().setArmor(EquipmentSlot.FEET, boots);
  }

  private void learn(int level) {
    bench.ability("agility", "enchanting", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
