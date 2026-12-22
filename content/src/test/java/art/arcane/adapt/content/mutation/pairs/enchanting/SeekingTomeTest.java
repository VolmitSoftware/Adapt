package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Discovery, third ability: Seeking Tome points a compass at treasure that fits the book. */
class SeekingTomeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void aSharpnessBookPointsAtADesertPyramid() {
    learn(1);
    assertThat(bench.handler("enchanting", "discovery", AbilitySlot.THIRD, SeekingTome.class)).isNotNull();
    Loc pyramid = place("desert_pyramid", 400D);
    place("jungle_temple", 200D);

    InventoryClickEvent click = Moves.bookClick(bench, FakeItem.of("compass"), Moves.book("sharpness", 2));
    assertThat(click.cursor().isEmpty()).isTrue();
    bench.player.holding(click.currentItem());
    use();

    assertThat(bench.player.compassTarget()).isEqualTo(pyramid);
  }

  @Test
  void whenNoPyramidIsInRangeItFallsBackToAJungleTemple() {
    learn(1);
    Loc temple = place("jungle_temple", 200D);
    charge(Moves.book("sharpness", 2));

    use();

    assertThat(bench.player.compassTarget()).isEqualTo(temple);
  }

  @Test
  void aRespirationBookPointsAtAShipwreck() {
    learn(1);
    Loc wreck = place("shipwreck", 300D);
    place("buried_treasure", 100D);
    charge(Moves.book("respiration", 1));

    use();

    assertThat(bench.player.compassTarget()).isEqualTo(wreck);
  }

  @Test
  void aFrostWalkerBookPointsAtAnIgloo() {
    learn(1);
    Loc igloo = place("igloo", 300D);
    charge(Moves.book("frost_walker", 1));

    use();

    assertThat(bench.player.compassTarget()).isEqualTo(igloo);
  }

  @Test
  void aMendingBookPointsAtBuriedTreasure() {
    learn(1);
    Loc treasure = place("buried_treasure", 300D);
    place("stronghold", 100D);
    charge(Moves.book("mending", 1));

    use();

    assertThat(bench.player.compassTarget()).isEqualTo(treasure);
  }

  @Test
  void theFrostFamilyWinsOverTheOthersOnOneBook() {
    learn(1);
    Loc igloo = place("igloo", 300D);
    place("desert_pyramid", 100D);
    FakeItem book = Moves.book("sharpness", 2);
    book.setStoredEnchantment(Id.minecraft("frost_walker"), 1);
    charge(book);

    use();

    assertThat(bench.player.compassTarget()).isEqualTo(igloo);
  }

  @Test
  void anEmptyChainFallsBackToARuinedPortal() {
    learn(1);
    Loc portal = place("ruined_portal", 150D);
    charge(Moves.book("sharpness", 2));

    use();

    assertThat(bench.player.compassTarget()).isEqualTo(portal);
  }

  @Test
  void aFullMissKeepsThePulse() {
    learn(1);
    ItemRef charged = charge(Moves.book("sharpness", 2));

    use();

    assertThat(bench.player.compassTarget()).isNull();
    assertThat(bench.player.inventory().mainHand().isSimilar(charged)).isTrue();
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("No blade treasure nearby"));
  }

  @Test
  void theTopLevelChargesTenPulses() {
    learn(3).getConfig().pulseCooldownMillis = 0L;
    Loc pyramid = place("desert_pyramid", 400D);
    charge(Moves.book("sharpness", 2));

    for (int pulse = 0; pulse < 9; pulse++) {
      use();
    }
    bench.player.setCompassTarget(null);
    use();
    assertThat(bench.player.compassTarget()).isEqualTo(pyramid);
    bench.player.setCompassTarget(null);
    use();

    assertThat(bench.player.compassTarget()).isNull();
  }

  @Test
  void aSecondPulseInsideTheCooldownDoesNothing() {
    learn(3);
    place("desert_pyramid", 400D);
    charge(Moves.book("sharpness", 2));
    use();
    bench.player.setCompassTarget(null);

    use();

    assertThat(bench.player.compassTarget()).isNull();
  }

  @Test
  void aCurseOnlyBookStaysOnTheCursor() {
    learn(3);

    InventoryClickEvent click = Moves.bookClick(bench, FakeItem.of("compass"), Moves.book("binding_curse", 1));

    assertThat(click.cursor().isEmpty()).isFalse();
  }

  @Test
  void aStackOfCompassesIsRefusedWithAReasonAndKeepsTheBook() {
    learn(1);
    FakeItem compasses = FakeItem.of("compass");
    compasses.setAmount(2);

    InventoryClickEvent click = Moves.bookClick(bench, compasses, Moves.book("mending", 1));

    assertThat(click.isCancelled()).isTrue();
    assertThat(click.cursor().isEmpty()).isFalse();
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("One compass at a time"));
  }

  private SeekingTome learn(int level) {
    bench.ability("enchanting", "discovery", AbilitySlot.THIRD, level);
    return bench.handler("enchanting", "discovery", AbilitySlot.THIRD, SeekingTome.class);
  }

  private Loc place(String structure, double x) {
    Loc at = new Loc(bench.world, x, 60D, 0D, 0F, 0F);
    bench.world.nearestStructure(Id.minecraft(structure), at);
    return at;
  }

  private ItemRef charge(ItemRef book) {
    ItemRef charged = Moves.bookClick(bench, FakeItem.of("compass"), book).currentItem();
    bench.player.holding(charged);
    return charged;
  }

  private void use() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
