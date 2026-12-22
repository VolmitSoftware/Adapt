package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.BrewingHaste;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Pickaxes leading Brewing, first ability: Rush Tonic lifts drunk Haste with a pickaxe and mining tops brews back up. */
class RushTonicTest {
  private static final Id HASTE = Id.minecraft("haste");
  private static final Id NIGHT_VISION = Id.minecraft("night_vision");
  private static final int BREWED = 3_600;

  @TempDir
  Path data;

  private SignatureBench bench;
  private double base;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillBrewing.class));
    for (Id effect : List.of(HASTE, NIGHT_VISION, Id.minecraft("fire_resistance"))) {
      bench.platform.host().effect(effect, EffectCategory.BENEFICIAL, false);
    }
    PickaxeKit.pickaxe(bench);
    bench.world.set(0, 60, 1, "stone").set(1, 60, 1, "stone");
    base = bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("pickaxe", "brewing", AbilitySlot.FIRST, level);
    PickaxeKit.learn(bench, "brewing", BrewingHaste.class, 1);
  }

  /** Drinks a potion the player brewed: its effect lands, then the drink is reported. */
  private void drink(EffectInstance effect) {
    ItemRef bottle = Potions.of(Potions.Type.REGULAR).addEffect(effect).build();
    Brews.stamp(bottle, bench.player.uuid());
    bench.player.addEffect(effect);
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, bottle, Hand.MAIN_HAND, FakeItem.of("glass_bottle")));
  }

  /** Leaves {@code type} on the player with {@code ticks} left, as if it had been running a while. */
  private void wearDown(Id type, int ticks) {
    EffectInstance running = bench.player.effect(type);
    bench.player.removeEffect(type);
    bench.player.addEffect(EffectInstance.of(type, ticks, running.amplifier()));
  }

  private void dig() {
    bench.adapt.post(new BlockDamageEvent(bench.player, bench.world.blockAt(0, 60, 1), bench.player.inventory().mainHand(), false));
  }

  private double speed() {
    return bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);
  }

  private static double hasteFactor(int hasteLevel) {
    return 1D + 0.2D * hasteLevel;
  }

  @Test
  void drunkHasteTwoMinesAsHasteThreeWithAPickaxeAtLevelOne() {
    learn(1);
    drink(EffectInstance.of(HASTE, BREWED, 1));

    dig();

    assertThat(speed()).isCloseTo(base * hasteFactor(3) / hasteFactor(2), within(1.0E-6D));
  }

  @Test
  void levelThreeAddsTwoHasteLevels() {
    learn(3);
    drink(EffectInstance.of(HASTE, BREWED, 1));

    dig();

    assertThat(speed()).isCloseTo(base * hasteFactor(4) / hasteFactor(2), within(1.0E-6D));
  }

  @Test
  void theBonusNeedsAPickaxeInHand() {
    learn(1);
    drink(EffectInstance.of(HASTE, BREWED, 1));
    bench.player.holding(FakeItem.tool("iron_shovel", 250));

    dig();

    assertThat(speed()).isEqualTo(base);
  }

  @Test
  void beaconHasteGetsNoBonusAndNoRefill() {
    learn(3);
    bench.player.addEffect(EffectInstance.of(HASTE, 200, 1).withAmbient(true));

    dig();
    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));

    assertThat(speed()).isEqualTo(base);
    assertThat(bench.player.effect(HASTE).durationTicks()).isLessThanOrEqualTo(200);
  }

  @Test
  void eachNaturalBlockRefillsDrunkEffects() {
    learn(1);
    drink(EffectInstance.of(HASTE, BREWED, 1));
    drink(EffectInstance.of(NIGHT_VISION, BREWED, 0));
    wearDown(HASTE, 1_000);
    wearDown(NIGHT_VISION, 1_000);

    bench.breakBlock(bench.world.blockAt(0, 60, 1));

    assertThat(bench.player.effect(HASTE).durationTicks()).isEqualTo(1_010);
    assertThat(bench.player.effect(NIGHT_VISION).durationTicks()).isEqualTo(1_010);
  }

  @Test
  void aHigherLevelGivesMoreTimeBack() {
    learn(3);
    drink(EffectInstance.of(NIGHT_VISION, BREWED, 0));
    wearDown(NIGHT_VISION, 1_000);

    bench.breakBlock(bench.world.blockAt(0, 60, 1));

    assertThat(bench.player.effect(NIGHT_VISION).durationTicks()).isEqualTo(1_020);
  }

  @Test
  void refillsNeverPassTheBrewedLength() {
    learn(3);
    drink(EffectInstance.of(NIGHT_VISION, BREWED, 0));
    wearDown(NIGHT_VISION, BREWED - 5);

    bench.breakBlock(bench.world.blockAt(0, 60, 1));
    bench.breakBlock(bench.world.blockAt(1, 60, 1));

    assertThat(bench.player.effect(NIGHT_VISION).durationTicks()).isEqualTo(BREWED);
  }

  @Test
  void aPlacedBlockRefillsNothing() {
    learn(1);
    drink(EffectInstance.of(NIGHT_VISION, BREWED, 0));
    wearDown(NIGHT_VISION, 1_000);
    BlockRef placed = bench.world.blockAt(0, 60, 1);
    PlacedBlocks marks = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(placed, bench.player);
      bench.breakBlock(placed);
    } finally {
      marks.uninstall();
    }

    assertThat(bench.player.effect(NIGHT_VISION).durationTicks()).isEqualTo(1_000);
  }

  @Test
  void aStrangersPotionIsNotSustained() {
    learn(1);
    ItemRef bottle = Potions.of(Potions.Type.REGULAR).addEffect(EffectInstance.of(NIGHT_VISION, BREWED, 0)).build();
    Brews.stamp(bottle, UUID.randomUUID());
    bench.player.addEffect(EffectInstance.of(NIGHT_VISION, 1_000, 0));
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, bottle, Hand.MAIN_HAND, FakeItem.of("glass_bottle")));

    bench.breakBlock(bench.world.blockAt(0, 60, 1));

    assertThat(bench.player.effect(NIGHT_VISION).durationTicks()).isEqualTo(1_000);
  }

  @Test
  void theBonusEndsTenSecondsAfterThePickaxeLeavesTheHand() {
    learn(1);
    drink(EffectInstance.of(HASTE, BREWED, 1));
    dig();
    double boosted = speed();
    bench.player.inventory().setItem(1, FakeItem.tool("iron_sword", 250));

    bench.adapt.post(new PlayerItemHeldEvent(bench.player, 0, 1));
    bench.player.inventory().setHeldSlot(1);
    bench.advance(150);
    assertThat(speed()).isEqualTo(boosted);

    bench.advance(60);
    assertThat(speed()).isEqualTo(base);
  }
}
