package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.KineticsHeavyFrame;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Kinetics, third ability: Ballast Packs weigh down Heavy Frame's plant by how full they are. */
class BallastPacksTest {
  private static final double CLOSE = 1.0E-9D;

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillKinetics.class, "kinetics");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aFullPackClosesItsShareOfTheGap() {
    craft.ability(AbilitySlot.THIRD, 3, BallastPacks.class);
    KineticsHeavyFrame frame = craft.learn("kinetics", "kinetics/heavy_frame", 1, KineticsHeavyFrame.class);
    double bare = plantedWith(0, 0);
    carry(1, 9);

    double loaded = plant();

    assertThat(frame.getKbResist(1)).isCloseTo(0.4D, within(CLOSE));
    assertThat(loaded - bare).isCloseTo(0.6D * 0.3D, within(CLOSE));
  }

  @Test
  void aHalfFullPackAddsHalfAPack() {
    craft.ability(AbilitySlot.THIRD, 3, BallastPacks.class);
    craft.learn("kinetics", "kinetics/heavy_frame", 1, KineticsHeavyFrame.class);
    double bare = plantedWith(0, 0);
    carry(2, 4);

    double loaded = plant();

    assertThat(loaded - bare).isCloseTo(0.6D * (2 * 4D / 9D) * 0.3D, within(CLOSE));
  }

  @Test
  void anEmptyPackAddsNothing() {
    craft.ability(AbilitySlot.THIRD, 3, BallastPacks.class);
    craft.learn("kinetics", "kinetics/heavy_frame", 1, KineticsHeavyFrame.class);
    double bare = plantedWith(0, 0);
    carry(2, 0);

    assertThat(plant()).isCloseTo(bare, within(CLOSE));
  }

  @Test
  void fourFullPacksCountAsThree() {
    craft.ability(AbilitySlot.THIRD, 3, BallastPacks.class);
    craft.learn("kinetics", "kinetics/heavy_frame", 1, KineticsHeavyFrame.class);
    double bare = plantedWith(0, 0);
    carry(4, 9);

    double loaded = plant();

    assertThat(loaded - bare).isCloseTo(0.6D * 0.9D, within(CLOSE));
  }

  @Test
  void theBonusNeverPassesFullImmunity() {
    craft.ability(AbilitySlot.THIRD, 3, BallastPacks.class);
    KineticsHeavyFrame frame = craft.learn("kinetics", "kinetics/heavy_frame", 5, KineticsHeavyFrame.class);
    double bare = plantedWith(0, 0);
    carry(3, 9);

    double loaded = plant();

    assertThat(frame.getKbResist(5)).isCloseTo(0.8D, within(CLOSE));
    assertThat(loaded - bare).isCloseTo(0.2D * 0.9D, within(CLOSE));
    assertThat(frame.getKbResist(5) + loaded - bare).isLessThan(1D);
  }

  @Test
  void packsCountWithoutAnyOtherSetup() {
    craft.ability(AbilitySlot.THIRD, 1, BallastPacks.class);
    craft.learn("kinetics", "kinetics/heavy_frame", 1, KineticsHeavyFrame.class);
    double bare = plantedWith(0, 0);
    carry(1, 3);

    double loaded = plant();

    assertThat(loaded - bare).isCloseTo(0.6D * (3D / 9D) * 0.2D, within(CLOSE));
  }

  @Test
  void aLatchedPlantKeepsTheBallast() {
    craft.ability(AbilitySlot.THIRD, 3, BallastPacks.class);
    KineticsHeavyFrame frame = craft.learn("kinetics", "kinetics/heavy_frame", 1, KineticsHeavyFrame.class);
    assertThat(PlayerPreferences.set(frame, craft.bench.profile, KineticsHeavyFrame.CONTROL,
        KineticsHeavyFrame.Control.LATCH)).isTrue();
    double before = resistance();
    carry(1, 9);
    sneak(true);
    sneak(false);
    double latched = resistance();

    sneak(true);
    sneak(false);

    assertThat(latched - before).isCloseTo(frame.getKbResist(1) + 0.6D * 0.3D, within(CLOSE));
    assertThat(resistance()).isCloseTo(before, within(CLOSE));
  }

  @Test
  void swappingOffTheMaceDropsTheBallast() {
    craft.ability(AbilitySlot.THIRD, 3, BallastPacks.class);
    craft.learn("kinetics", "kinetics/heavy_frame", 1, KineticsHeavyFrame.class);
    double before = resistance();
    carry(1, 9);
    sneak(true);
    craft.bench.player.inventory().setItem(1, FakeItem.of("iron_sword"));

    craft.bench.adapt.post(new PlayerItemHeldEvent(craft.bench.player, 0, 1));
    craft.bench.player.inventory().setHeldSlot(1);
    craft.bench.advance(1);

    assertThat(resistance()).isCloseTo(before, within(CLOSE));
  }

  @Test
  void standingUpTakesTheBallastOff() {
    craft.ability(AbilitySlot.THIRD, 3, BallastPacks.class);
    craft.learn("kinetics", "kinetics/heavy_frame", 1, KineticsHeavyFrame.class);
    double before = resistance();
    carry(2, 9);
    sneak(true);

    sneak(false);

    assertThat(resistance()).isCloseTo(before, within(CLOSE));
  }

  private double plantedWith(int packs, int used) {
    carry(packs, used);
    double value = plant();
    sneak(false);
    return value;
  }

  private double plant() {
    sneak(true);
    return resistance();
  }

  private double resistance() {
    return craft.bench.player.attributeValue(Attributes.KNOCKBACK_RESISTANCE);
  }

  private void carry(int packs, int used) {
    for (int pack = 0; pack < 4; pack++) {
      craft.bench.player.inventory().setItem(10 + pack, pack < packs
          ? BackpackItem.create(BackpackItem.Data.of("pack" + pack, BackpackItem.Mode.SLOTS, 9, used))
          : FakeItem.empty());
    }
  }

  private void sneak(boolean sneaking) {
    craft.bench.player.holding(FakeItem.of("mace"));
    craft.bench.player.setSneaking(sneaking);
    craft.bench.adapt.post(new PlayerToggleSneakEvent(craft.bench.player, sneaking));
    craft.bench.advance(1);
  }
}
