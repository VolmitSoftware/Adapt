package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.event.SkillUnmutateEvent;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.mutation.engine.MutationEngine;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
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

/**
 * The quote an enchanting offer boost holds from the prepare that showed it to the enchant that takes it, through
 * Ender Shelf: the take spends it once, and a close, quit, unmutate or unboosted prepare leaves nothing to charge.
 */
class OfferQuoteTest {
  private static final int BOOKS = 6;

  @TempDir
  Path data;

  private SignatureBench bench;
  private EnderShelf shelf;
  private SkillPair pair;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillRift.class));
    pair = bench.ability("enchanting", "rift", AbilitySlot.FIRST, 1).getPair();
    shelf = bench.handler("enchanting", "rift", AbilitySlot.FIRST, EnderShelf.class);
    PairCooldowns.set(shelf, 60_000L);
    for (int slot = 0; slot < BOOKS; slot++) {
      bench.player.enderChest().setItem(slot, Moves.book("unbreaking", 1));
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theEnchantSpendsTheQuoteOnce() {
    assertThat(offerCost()).isEqualTo(8);
    bench.renderMutationGesture();
    assertThat(glints()).isZero();
    enchant();

    assertThat(bench.ready(shelf)).isFalse();
    assertThat(engine().spendQuote(shelf, bench.player)).isFalse();
    assertThat(glints()).isEqualTo(3);
  }

  private long glints() {
    var accent = Particles.dustTransition(Rgb.of(0xFF55FF), Rgb.of(0xAA00AA), 0.48F);
    return bench.platform.fx().particles().stream()
        .filter(p -> p.spec().equals(accent) && bench.player.equals(p.viewer())).count();
  }

  @Test
  void aLaterPrepareWithoutTheBoostLeavesNothingToCharge() {
    assertThat(offerCost()).isEqualTo(8);
    for (int slot = 0; slot < BOOKS; slot++) {
      bench.player.enderChest().setItem(slot, FakeItem.empty());
    }
    assertThat(offerCost()).isEqualTo(5);
    enchant();

    assertThat(bench.ready(shelf)).isTrue();
    assertThat(glints()).isZero();
  }

  @Test
  void closingTheTableDropsTheQuote() {
    assertThat(offerCost()).isEqualTo(8);
    bench.adapt.post(new InventoryCloseEvent(bench.player, InventoryKind.ENCHANTING));
    enchant();

    assertThat(bench.ready(shelf)).isTrue();
    assertThat(glints()).isZero();
  }

  @Test
  void quittingDropsTheQuote() {
    assertThat(offerCost()).isEqualTo(8);
    engine().on(new PlayerQuitEvent(bench.player));
    enchant();

    assertThat(bench.ready(shelf)).isTrue();
    assertThat(glints()).isZero();
  }

  @Test
  void unmutatingDropsTheQuote() {
    assertThat(offerCost()).isEqualTo(8);
    engine().on(new SkillUnmutateEvent(bench.player, pair));

    assertThat(engine().spendQuote(shelf, bench.player)).isFalse();
  }

  private MutationEngine engine() {
    return bench.registry.getMutationEngine();
  }

  private int offerCost() {
    return Moves.prepare(bench, FakeItem.tool("iron_pickaxe", 250), new EnchantOffer(Id.minecraft("efficiency"), 1, 5))
        .offers().getFirst().cost();
  }

  private void enchant() {
    Moves.enchant(bench, FakeItem.tool("iron_pickaxe", 250), 0, 8, new HashMap<>(Map.of(Id.minecraft("efficiency"), 1)));
    bench.renderMutationGesture();
  }
}
