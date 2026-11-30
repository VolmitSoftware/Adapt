package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class BarteredLoreTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillEnchanting.class, "enchanting");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aCreditedBarterAddsASoulSpeedOrFireProtectionBook() {
    BarteredLore ability = nether.learn(AbilitySlot.THIRD, 1, BarteredLore.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    ItemRef book = nether.barter("quartz").outcome().get(1);

    assertThat(book.type()).isEqualTo(BarteredLore.ENCHANTED_BOOK);
    assertThat(book.storedEnchantments().keySet()).containsAnyOf(BarteredLore.SOUL_SPEED, BarteredLore.FIRE_PROTECTION);
  }

  @Test
  void eachLevelRollsItsOwnChance() {
    BarteredLore ability = nether.learn(AbilitySlot.THIRD, 1, BarteredLore.class);
    ability.getConfig().chanceByLevel = new double[]{0D, 1D, 1D};

    assertThat(nether.barter("quartz").outcome()).hasSize(1);
  }

  @Test
  void aPlayerWithoutItGetsThePlainBarter() {
    nether.mutateOnly();

    assertThat(nether.barter("quartz").outcome()).hasSize(1);
  }
}
