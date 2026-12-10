package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.ServerTier;
import art.arcane.adapt.testkit.ThrowingPresentation;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Enchanting, first ability: Library Wing counts your far shelves. */
class LibraryWingTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "enchanting", SkillEnchanting.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void yourShelvesAcrossTheRoomRaiseTheOffers() {
    rig.learn(AbilitySlot.FIRST, 1, LibraryWing.class);
    BlockRef table = rig.block(0, SignatureBench.Y, 0, "enchanting_table");
    for (int x = 0; x < 6; x++) {
      rig.place(x, SignatureBench.Y, 6, "bookshelf");
    }
    List<EnchantOffer> offers = new ArrayList<>(List.of(new EnchantOffer(Id.minecraft("sharpness"), 1, 5)));

    rig.bench.adapt.post(new PrepareItemEnchantEvent(rig.bench.player, table, FakeItem.of("iron_sword"), 0, offers));

    assertThat(offers.getFirst().cost()).isGreaterThan(5);
  }

  @Test
  void theEnchantStartsTheCooldownAndThePreparesDoNot() {
    LibraryWing wing = rig.learn(AbilitySlot.FIRST, 1, LibraryWing.class);
    PairCooldowns.set(wing, 60_000L);
    BlockRef table = rig.block(0, SignatureBench.Y, 0, "enchanting_table");
    for (int x = 0; x < 6; x++) {
      rig.place(x, SignatureBench.Y, 6, "bookshelf");
    }

    assertThat(offerCost(table)).isGreaterThan(5);
    assertThat(offerCost(table)).isGreaterThan(5);
    assertThat(rig.bench.ready(wing)).isTrue();
    rig.bench.adapt.post(new EnchantItemEvent(rig.bench.player, table, FakeItem.of("iron_sword"), 0,
        new HashMap<>(Map.of(Id.minecraft("sharpness"), 1)), 11));
    assertThat(rig.bench.ready(wing)).isFalse();
  }

  @Test
  void aWholeWallOfShelvesHoldsTheQuoteUntilTheEnchantSpendsIt() {
    LibraryWing wing = rig.learn(AbilitySlot.FIRST, 1, LibraryWing.class);
    PairCooldowns.set(wing, 60_000L);
    BlockRef table = rig.block(0, SignatureBench.Y, 0, "enchanting_table");
    for (int x = -4; x <= 4; x++) {
      rig.place(x, SignatureBench.Y, 6, "bookshelf");
    }

    assertThat(offerCost(table)).isGreaterThan(5);
    assertThat(rig.bench.ready(wing)).isTrue();
    rig.bench.adapt.post(new EnchantItemEvent(rig.bench.player, table, FakeItem.of("iron_sword"), 0,
        new HashMap<>(Map.of(Id.minecraft("sharpness"), 1)), 14));
    assertThat(rig.bench.ready(wing)).isFalse();
  }

  @Test
  void aPrepareWhoseGlyphCueFailsStillRaisesTheOffersAndTheEnchantStartsTheCooldown() {
    LibraryWing wing = rig.learn(AbilitySlot.FIRST, 1, LibraryWing.class);
    PairCooldowns.set(wing, 60_000L);
    BlockRef table = rig.block(0, SignatureBench.Y, 0, "enchanting_table");
    for (int x = 0; x < 6; x++) {
      rig.place(x, SignatureBench.Y, 6, "bookshelf");
    }
    AdaptPorts.install(ServerTier.class, ServerTier.MODDED);
    RuntimeException failure = ThrowingPresentation.install(FidelityChannels.Transport.class);

    assertThat(offerCost(table)).isGreaterThan(5);
    rig.bench.adapt.post(new EnchantItemEvent(rig.bench.player, table, FakeItem.of("iron_sword"), 0,
        new HashMap<>(Map.of(Id.minecraft("sharpness"), 1)), 11));

    assertThat(rig.bench.ready(wing)).isFalse();
    assertThat(rig.bench.platform.log().errors()).contains(failure);
  }

  @Test
  void shelvesYouDidNotPlaceAddNothing() {
    rig.learn(AbilitySlot.FIRST, 3, LibraryWing.class);
    BlockRef table = rig.block(0, SignatureBench.Y, 0, "enchanting_table");
    rig.block(3, SignatureBench.Y, 6, "bookshelf");
    List<EnchantOffer> offers = new ArrayList<>(List.of(new EnchantOffer(Id.minecraft("sharpness"), 1, 5)));

    rig.bench.adapt.post(new PrepareItemEnchantEvent(rig.bench.player, table, FakeItem.of("iron_sword"), 0, offers));

    assertThat(offers.getFirst().cost()).isEqualTo(5);
  }

  private int offerCost(BlockRef table) {
    List<EnchantOffer> offers = new ArrayList<>(List.of(new EnchantOffer(Id.minecraft("sharpness"), 1, 5)));
    rig.bench.adapt.post(new PrepareItemEnchantEvent(rig.bench.player, table, FakeItem.of("iron_sword"), 0, offers));
    return offers.getFirst().cost();
  }
}
