package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Nether, first ability: Blackstone Library powers a table with nether stone. */
class BlackstoneLibraryTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final List<Id> FIRE = List.of(Id.minecraft("fire_aspect"), Id.minecraft("flame"), Id.minecraft("fire_protection"));

  @Test
  void fourBlackstoneCountAsFourShelves() {
    bench.ability("enchanting", "nether", AbilitySlot.FIRST, 1);
    bench.handler("enchanting", "nether", AbilitySlot.FIRST, BlackstoneLibrary.class).getConfig().leanByLevel = new double[]{0D, 0D, 0D};
    ring(4);

    assertThat(prepare().offers().getFirst().cost()).isEqualTo(9);
  }

  @Test
  void aFullLeanTurnsTheOfferToFireAndTheEnchantAddsIt() {
    bench.ability("enchanting", "nether", AbilitySlot.FIRST, 3);
    bench.handler("enchanting", "nether", AbilitySlot.FIRST, BlackstoneLibrary.class).getConfig().leanByLevel = new double[]{1D, 1D, 1D};
    ring(2);

    Id offered = prepare().offers().getFirst().enchantment();
    EnchantItemEvent taken = Moves.enchant(bench, FakeItem.tool("iron_sword", 250), 0, 5, new HashMap<>(Map.of(Id.minecraft("sharpness"), 1)));

    assertThat(FIRE).contains(offered);
    assertThat(taken.enchantsToAdd()).containsKey(offered);
  }

  @Test
  void aTableWithoutNetherStoneIsLeftAlone() {
    bench.ability("enchanting", "nether", AbilitySlot.FIRST, 3);

    assertThat(prepare().offers().getFirst().cost()).isEqualTo(5);
  }

  @Test
  void theBlackstoneShowsOnEveryPrepareAndOnlyTheEnchantStartsTheCooldown() {
    bench.ability("enchanting", "nether", AbilitySlot.FIRST, 1);
    BlackstoneLibrary library = bench.handler("enchanting", "nether", AbilitySlot.FIRST, BlackstoneLibrary.class);
    library.getConfig().leanByLevel = new double[]{0D, 0D, 0D};
    PairCooldowns.set(library, 60_000L);
    ring(4);

    assertThat(prepare().offers().getFirst().cost()).isEqualTo(9);
    assertThat(prepare().offers().getFirst().cost()).isEqualTo(9);
    assertThat(bench.ready(library)).isTrue();
    enchant();
    assertThat(bench.ready(library)).isFalse();
  }

  @Test
  void anEnchantFromATableWithoutNetherStoneStartsNoCooldown() {
    bench.ability("enchanting", "nether", AbilitySlot.FIRST, 1);
    BlackstoneLibrary library = bench.handler("enchanting", "nether", AbilitySlot.FIRST, BlackstoneLibrary.class);
    PairCooldowns.set(library, 60_000L);

    assertThat(prepare().offers().getFirst().cost()).isEqualTo(5);
    enchant();
    assertThat(bench.ready(library)).isTrue();
  }

  private void ring(int blocks) {
    int[] xs = {0, 1, 3, 4};
    for (int i = 0; i < blocks; i++) {
      bench.world.set(xs[i], SignatureBench.Y, 2, "blackstone");
    }
  }

  private PrepareItemEnchantEvent prepare() {
    return Moves.prepare(bench, FakeItem.tool("iron_sword", 250), new EnchantOffer(Id.minecraft("sharpness"), 1, 5));
  }

  private void enchant() {
    Moves.enchant(bench, FakeItem.tool("iron_sword", 250), 0, 9, new HashMap<>(Map.of(Id.minecraft("sharpness"), 1)));
  }
}
