package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Excavation leading Brewing, second ability: Steeped Spoil stretches and steps up potion effects while you dig. */
class SteepedSpoilTest {
  private static final int Y = SignatureBench.Y;
  private static final Id HASTE = Id.minecraft("haste");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private SignatureBench bench;
  private int dug;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillBrewing.class));
    for (Id effect : List.of(HASTE, SPEED, RESISTANCE)) {
      bench.platform.host().effect(effect, EffectCategory.BENEFICIAL, false);
    }
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "brewing", AbilitySlot.SECOND, level, Map.of());
    assertThat(bench.handler("excavation", "brewing", AbilitySlot.SECOND, SteepedSpoil.class)).isNotNull();
  }

  private void apply(Id type, int ticks, int amplifier, EntityPotionEffectEvent.Cause cause) {
    EffectInstance effect = EffectInstance.of(type, ticks, amplifier);
    bench.player.addEffect(effect);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, type, null, effect, EntityPotionEffectEvent.Action.ADDED,
        cause));
  }

  private void drink(Id type, int ticks, int amplifier) {
    apply(type, ticks, amplifier, EntityPotionEffectEvent.Cause.POTION_DRINK);
  }

  private void dig() {
    Ground.dig(bench, 3 + dug++, Y - 1, 3, "dirt");
  }

  private int ticks(Id type) {
    EffectInstance active = bench.player.effect(type);
    return active == null ? 0 : active.durationTicks();
  }

  private int amplifier(Id type) {
    return bench.player.effect(type).amplifier();
  }

  @Test
  void aSwingExtendsEachBeneficialEffectByTheLevelAmount() {
    learn(1);
    drink(HASTE, 600, 0);
    drink(SPEED, 600, 0);
    drink(POISON, 600, 0);

    dig();

    assertThat(ticks(HASTE)).isEqualTo(640);
    assertThat(ticks(SPEED)).isEqualTo(640);
    assertThat(ticks(POISON)).as("harmful effects are not stretched").isEqualTo(600);
  }

  @Test
  void theLevelRaisesTheExtension() {
    learn(3);
    drink(SPEED, 600, 0);

    dig();

    assertThat(ticks(SPEED)).isEqualTo(680);
  }

  @Test
  void theTotalLifetimeNeverPassesTheCapTimesTheBrewedDuration() {
    learn(1);
    drink(SPEED, 100, 0);

    for (int i = 0; i < 10; i++) {
      dig();
    }
    assertThat(ticks(SPEED)).isEqualTo(200);
    bench.advance(50);
    dig();

    assertThat(ticks(SPEED)).as("50 ticks already gone of the 200 total").isEqualTo(200);
  }

  @Test
  void aNineBlockLandshaperSwingCountsOnce() {
    learn(1);
    Ground.landshaper(bench);
    for (int x = -1; x <= 1; x++) {
      for (int y = Y - 1; y <= Y + 1; y++) {
        bench.world.set(x, y, 3, "dirt");
      }
    }
    drink(SPEED, 600, 0);

    bench.platform.protection().attemptBreak(bench.player, bench.world.blockAt(0, Y, 3));
    bench.advance(5);

    assertThat(bench.world.blockAt(1, Y, 3).isAir() || bench.world.blockAt(0, Y + 1, 3).isAir()).isTrue();
    assertThat(ticks(SPEED)).isEqualTo(640);
  }

  @Test
  void hasteTwoReadsAsHasteThreeWhileDiggingAndDropsBackAfter() {
    learn(1);
    drink(HASTE, 600, 1);

    dig();
    int during = amplifier(HASTE);
    bench.advance(50);
    int stillDigging = amplifier(HASTE);
    bench.advance(20);

    assertThat(during).isEqualTo(2);
    assertThat(stillDigging).isEqualTo(2);
    assertThat(amplifier(HASTE)).isEqualTo(1);
    assertThat(ticks(HASTE)).as("the stretch stays").isEqualTo(640);
  }

  @Test
  void resistanceNeverPassesLevelTwoAndHasteNeverPassesThree() {
    learn(3);
    drink(RESISTANCE, 600, 1);
    drink(HASTE, 600, 2);

    dig();

    assertThat(amplifier(RESISTANCE)).isEqualTo(1);
    assertThat(amplifier(HASTE)).isEqualTo(2);
  }

  @Test
  void placedBlocksDoNotCount() {
    learn(3);
    drink(SPEED, 600, 0);
    PlacedBlocks store = PlacedBlocks.install();
    try {
      BlockRef block = bench.world.set(3, Y - 1, 3, "dirt").blockAt(3, Y - 1, 3);
      XpProvenance.recordPlacement(block, bench.player);
      bench.platform.protection().attemptBreak(bench.player, block);
    } finally {
      store.uninstall();
    }

    assertThat(ticks(SPEED)).isEqualTo(600);
    assertThat(amplifier(SPEED)).isZero();
  }

  @Test
  void beaconEffectsAreIgnored() {
    learn(3);
    apply(HASTE, 600, 1, EntityPotionEffectEvent.Cause.BEACON);

    dig();

    assertThat(ticks(HASTE)).isEqualTo(600);
    assertThat(amplifier(HASTE)).isEqualTo(1);
  }

  @Test
  void logoutDropsTheStep() {
    learn(1);
    drink(HASTE, 600, 0);
    dig();

    bench.adapt.post(new PlayerQuitEvent(bench.player));

    assertThat(amplifier(HASTE)).isZero();
  }
}
