package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.content.mutation.pairs.herbalism.HerbalismCueSpy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HerbalismHungryShieldTest {
  private static final HerbalismHungryShield.Config CFG = new HerbalismHungryShield.Config();

  @TempDir
  Path data;

  @Test
  void hudFlashSendsAHeldEdgeTintWithFadeIn() {
    ScreenFx flash = HerbalismHungryShield.flash(HerbalismHungryShield.SHANK_AMBER);
    assertThat(flash.fadeInTicks()).isGreaterThanOrEqualTo(3);
    assertThat(flash.holdTicks()).isEqualTo(20);
    assertThat(flash.fadeOutTicks()).isGreaterThanOrEqualTo(5);
    assertThat(flash.strength()).isEqualTo(0.25F);
  }

  @Test
  void hudFlashKeepsTheColour() {
    Rgb crimson = new Rgb(150, 20, 30);
    assertThat(HerbalismHungryShield.flash(crimson).color()).isEqualTo(crimson);
  }

  @Test
  void absorbFxSendsHungerGuardOnThePlayerEntityWithoutAShieldSound() {
    SignatureBench bench = new SignatureBench(data, List.of(SkillHerbalism.class));
    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      HerbalismHungryShield owner = (HerbalismHungryShield) bench.registry.getAdaptation(HerbalismHungryShield.ID);
      HerbalismHungryShield.absorbFx(owner, bench.player, 1.5D, 4);

      List<HerbalismCueSpy.Sent> sent = spy.named("hunger_guard");
      assertThat(sent).hasSize(1);
      assertThat(sent.get(0).entity()).isSameAs(bench.player);
      assertThat(bench.player.heardSounds()).doesNotContain(Id.minecraft("item.shield.block"))
          .contains(Id.minecraft("entity.generic.eat"));
    } finally {
      bench.close();
    }
  }

  @Test
  void shieldBreakFallbackPlaysTheDripleafTilt() {
    SignatureBench bench = new SignatureBench(data, List.of(SkillHerbalism.class));
    try {
      HerbalismHungryShield owner = (HerbalismHungryShield) bench.registry.getAdaptation(HerbalismHungryShield.ID);
      HerbalismHungryShield.shieldBreakFx(owner, bench.player);

      assertThat(bench.player.heardSounds()).contains(Id.minecraft("block.big_dripleaf.tilt_down"))
          .doesNotContain(Id.minecraft("block.note_block.bass"));
    } finally {
      bench.close();
    }
  }

  @Test
  void absorbedDamageIsPartialWhenHungerCannotCoverTheWholeHit() {
    assertThat(HerbalismHungerShield.absorbedDamage(20D, 0.5D, 10D, 6)).isEqualTo(4D);
    assertThat(HerbalismHungerShield.absorbedDamage(20D, 0.5D, 20D, 6)).isEqualTo(10D);
  }

  @Test
  void absorbedDamageIsZeroWithoutSpareHunger() {
    assertThat(HerbalismHungerShield.absorbedDamage(20D, 0.5D, 6D, 6)).isZero();
    assertThat(HerbalismHungerShield.absorbedDamage(20D, 0.5D, 2D, 6)).isZero();
  }

  @Test
  void absorbedDamageRejectsInvalidInput() {
    assertThat(HerbalismHungerShield.absorbedDamage(0D, 0.5D, 20D, 6)).isZero();
    assertThat(HerbalismHungerShield.absorbedDamage(-4D, 0.5D, 20D, 6)).isZero();
    assertThat(HerbalismHungerShield.absorbedDamage(20D, 0D, 20D, 6)).isZero();
    assertThat(HerbalismHungerShield.absorbedDamage(Double.NaN, 0.5D, 20D, 6)).isZero();
    assertThat(HerbalismHungerShield.absorbedDamage(20D, Double.POSITIVE_INFINITY, 20D, 6)).isZero();
    assertThat(HerbalismHungerShield.absorbedDamage(20D, 0.5D, Double.NaN, 6)).isZero();
  }

  @Test
  void levelOneCoversOnlyTheBasicCauses() {
    assertThat(HerbalismHungryShield.covers(DamageCause.CONTACT, 1, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.CRAMMING, 1, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.DROWNING, 1, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.SUFFOCATION, 1, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.FLY_INTO_WALL, 1, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.HOT_FLOOR, 1, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.FREEZE, 1, CFG)).isTrue();

    assertThat(HerbalismHungryShield.covers(DamageCause.ENTITY_ATTACK, 1, CFG)).isFalse();
    assertThat(HerbalismHungryShield.covers(DamageCause.FIRE, 1, CFG)).isFalse();
    assertThat(HerbalismHungryShield.covers(DamageCause.PROJECTILE, 1, CFG)).isFalse();
    assertThat(HerbalismHungryShield.covers(DamageCause.MAGIC, 1, CFG)).isFalse();
  }

  @Test
  void levelTwoUnlocksMelee() {
    assertThat(HerbalismHungryShield.covers(DamageCause.ENTITY_ATTACK, 2, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.ENTITY_SWEEP_ATTACK, 2, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.THORNS, 2, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.FIRE, 2, CFG)).isFalse();
  }

  @Test
  void levelThreeUnlocksFire() {
    assertThat(HerbalismHungryShield.covers(DamageCause.FIRE, 3, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.FIRE_TICK, 3, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.LAVA, 3, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.CAMPFIRE, 3, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.PROJECTILE, 3, CFG)).isFalse();
  }

  @Test
  void levelFourUnlocksBurst() {
    assertThat(HerbalismHungryShield.covers(DamageCause.PROJECTILE, 4, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.BLOCK_EXPLOSION, 4, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.ENTITY_EXPLOSION, 4, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.FALLING_BLOCK, 4, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.LIGHTNING, 4, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.MAGIC, 4, CFG)).isFalse();
  }

  @Test
  void levelFiveUnlocksMagic() {
    assertThat(HerbalismHungryShield.covers(DamageCause.MAGIC, 5, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.POISON, 5, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.WITHER, 5, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.DRAGON_BREATH, 5, CFG)).isTrue();
    assertThat(HerbalismHungryShield.covers(DamageCause.SONIC_BOOM, 5, CFG)).isTrue();
  }

  @Test
  void fallAndUnavoidableCausesAreNeverCovered() {
    for (int level = 1; level <= 5; level++) {
      assertThat(HerbalismHungryShield.covers(DamageCause.FALL, level, CFG)).isFalse();
      assertThat(HerbalismHungryShield.covers(DamageCause.VOID, level, CFG)).isFalse();
      assertThat(HerbalismHungryShield.covers(DamageCause.KILL, level, CFG)).isFalse();
      assertThat(HerbalismHungryShield.covers(DamageCause.SUICIDE, level, CFG)).isFalse();
      assertThat(HerbalismHungryShield.covers(DamageCause.WORLD_BORDER, level, CFG)).isFalse();
      assertThat(HerbalismHungryShield.covers(DamageCause.CUSTOM, level, CFG)).isFalse();
      assertThat(HerbalismHungryShield.covers(DamageCause.STARVATION, level, CFG)).isFalse();
    }
  }

  @Test
  void coversRejectsMissingInput() {
    assertThat(HerbalismHungryShield.covers(null, 5, CFG)).isFalse();
    assertThat(HerbalismHungryShield.covers(DamageCause.CONTACT, 0, CFG)).isFalse();
    assertThat(HerbalismHungryShield.covers(DamageCause.CONTACT, 5, null)).isFalse();
  }

  @Test
  void damageOverTimeCausesAreRateLimited() {
    assertThat(HerbalismHungerShield.isDamageOverTime(DamageCause.FIRE)).isTrue();
    assertThat(HerbalismHungerShield.isDamageOverTime(DamageCause.FIRE_TICK)).isTrue();
    assertThat(HerbalismHungerShield.isDamageOverTime(DamageCause.LAVA)).isTrue();
    assertThat(HerbalismHungerShield.isDamageOverTime(DamageCause.CAMPFIRE)).isTrue();
    assertThat(HerbalismHungerShield.isDamageOverTime(DamageCause.HOT_FLOOR)).isTrue();
    assertThat(HerbalismHungerShield.isDamageOverTime(DamageCause.POISON)).isTrue();
    assertThat(HerbalismHungerShield.isDamageOverTime(DamageCause.WITHER)).isTrue();
    assertThat(HerbalismHungerShield.isDamageOverTime(DamageCause.DROWNING)).isTrue();
    assertThat(HerbalismHungerShield.isDamageOverTime(DamageCause.FREEZE)).isTrue();

    assertThat(HerbalismHungerShield.isDamageOverTime(DamageCause.ENTITY_ATTACK)).isFalse();
    assertThat(HerbalismHungerShield.isDamageOverTime(DamageCause.PROJECTILE)).isFalse();
    assertThat(HerbalismHungerShield.isDamageOverTime(null)).isFalse();
  }
}
