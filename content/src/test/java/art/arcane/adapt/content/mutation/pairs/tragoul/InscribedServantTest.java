package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Enchanting, third ability: Inscribed Servant copies book enchantments onto a servant's weapon. */
class InscribedServantTest {
  private static final Id POWER = Id.minecraft("power");
  private static final Id FLAME = Id.minecraft("flame");

  @TempDir
  Path data;

  private SignatureBench bench;
  private ServantBench servants;

  @AfterEach
  void stop() {
    bench.close();
  }

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillEnchanting.class));
    servants = new ServantBench(bench);
  }

  @Test
  void aServantRaisedWithABookTakesOneEnchantmentAndTheBookStays() {
    bench.ability("tragoul", "enchanting", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("tragoul", "enchanting", AbilitySlot.THIRD, InscribedServant.class)).isNotNull();
    ItemRef book = book();

    ServantTestRaise.ServantTestMob servant = servants.raise(book);

    assertThat(servant.equipment(EquipmentSlot.MAIN_HAND).enchantments()).hasSize(1);
    assertThat(bench.player.inventory().offHand().storedEnchantments()).hasSize(2);
  }

  @Test
  void theTopLevelCarriesTwoEnchantments() {
    bench.ability("tragoul", "enchanting", AbilitySlot.THIRD, 3);

    ServantTestRaise.ServantTestMob servant = servants.raise(book());

    assertThat(servant.equipment(EquipmentSlot.MAIN_HAND).enchantments()).containsKeys(POWER, FLAME);
  }

  @Test
  void aPlainBookInscribesNothing() {
    bench.ability("tragoul", "enchanting", AbilitySlot.THIRD, 3);

    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.of("book"));

    assertThat(servant.equipment(EquipmentSlot.MAIN_HAND).enchantments()).isEmpty();
  }

  private static ItemRef book() {
    ItemRef book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(POWER, 3);
    book.setStoredEnchantment(FLAME, 1);
    return book;
  }
}
