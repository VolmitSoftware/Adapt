package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Enchanting, third ability: Unwritten lifts enchantments onto books for stored time. */
class UnwrittenTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id LOOTING = Id.minecraft("looting");
  private static final Id UNBREAKING = Id.minecraft("unbreaking");
  private static final Id BOOK = Id.minecraft("enchanted_book");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level, double seconds) {
    bench.ability("chronos", "enchanting", AbilitySlot.THIRD, level);
    WatchBench.learnTimeLord(bench);
    AuraBench.bottle(bench, seconds);
  }

  private ItemRef sword() {
    ItemRef sword = FakeItem.tool("iron_sword", 250).enchant("sharpness", 5).enchant("looting", 3).enchant("unbreaking", 2);
    bench.player.inventory().setOffHand(sword);
    return sword;
  }

  /** Every book in the inventory, one entry per book even where the test inventory merged stacks. */
  private List<ItemRef> books() {
    List<ItemRef> found = new ArrayList<>();
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(BOOK)) {
        for (int copy = 0; copy < item.amount(); copy++) {
          found.add(item);
        }
      }
    }
    return found;
  }

  @Test
  void liftsByLevelRule() {
    learn(1, 500D);
    sword();

    AuraBench.use(bench, null);

    assertThat(books()).hasSize(1);
    assertThat(books().get(0).storedEnchantments()).isEqualTo(Map.of(SHARPNESS, 5));
    assertThat(bench.player.inventory().offHand().enchantmentLevel(SHARPNESS)).isZero();
    assertThat(bench.player.inventory().offHand().enchantments()).hasSize(2);
  }

  @Test
  void aHigherLevelLiftsMoreAtOnce() {
    learn(2, 500D);
    sword();

    AuraBench.use(bench, null);

    assertThat(books()).hasSize(3);
    assertThat(bench.player.inventory().offHand().enchantments()).isEmpty();
  }

  @Test
  void ascendedEnchantmentsStayOnTheItem() {
    learn(3, 500D);
    ItemRef sword = FakeItem.tool("iron_sword", 250).enchant("sharpness", 6).enchant("unbreaking", 3);
    bench.player.inventory().setOffHand(sword);

    AuraBench.use(bench, null);

    assertThat(bench.player.inventory().offHand().enchantmentLevel(SHARPNESS)).isEqualTo(6);
    assertThat(bench.player.inventory().offHand().enchantmentLevel(UNBREAKING)).isZero();
  }

  @Test
  void noBookAboveVanillaMaximumIsMade() {
    learn(3, 500D);
    bench.player.inventory().setOffHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 6).enchant("looting", 3));

    AuraBench.use(bench, null);

    for (ItemRef book : books()) {
      assertThat(book.storedEnchantments().values()).allMatch((Integer level) -> level <= 5);
    }
  }

  @Test
  void cursesStay() {
    learn(3, 500D);
    bench.player.inventory().setOffHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 3).enchant("vanishing_curse", 1));

    AuraBench.use(bench, null);

    assertThat(books()).hasSize(1);
    assertThat(bench.player.inventory().offHand().enchantmentLevel(Id.minecraft("vanishing_curse"))).isEqualTo(1);
  }

  @Test
  void booksAreRefusedAsInput() {
    learn(3, 500D);
    ItemRef book = new FakeItem(BOOK, 1);
    book.setStoredEnchantment(SHARPNESS, 3);
    bench.player.inventory().setOffHand(book);

    AuraBench.use(bench, null);

    assertThat(AuraBench.stored(bench)).isEqualTo(500D);
    assertThat(bench.player.inventory().offHand().storedEnchantments()).isEqualTo(Map.of(SHARPNESS, 3));
  }

  @Test
  void costPerEnchantment() {
    learn(2, 500D);
    sword();

    AuraBench.use(bench, null);

    assertThat(AuraBench.stored(bench)).isEqualTo(500D - 3D * 45D);
  }

  @Test
  void aShortBottleLiftsOnlyWhatItCanPayFor() {
    learn(2, 100D);
    sword();

    AuraBench.use(bench, null);

    assertThat(books()).hasSize(2);
    assertThat(AuraBench.stored(bench)).isEqualTo(10D);
  }

  @Test
  void withoutTheMutationNothingHappens() {
    WatchBench.learnTimeLord(bench);
    AuraBench.bottle(bench, 500D);
    sword();

    AuraBench.use(bench, null);

    assertThat(books()).isEmpty();
    assertThat(bench.player.inventory().offHand().enchantments()).hasSize(3);
  }
}
