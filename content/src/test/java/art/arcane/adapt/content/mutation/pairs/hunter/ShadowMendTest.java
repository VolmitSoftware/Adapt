package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterInvis;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Stealth, third ability: Shadow Mend strengthens Blood Frenzy's regeneration while hidden. */
class ShadowMendTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "stealth", SkillStealth.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void hiddenRegenerationIsOneLevelStrongerAndAQuarterLonger() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    EffectInstance plain = regeneration(false);

    EffectInstance hidden = regeneration(true);

    assertThat(hidden.amplifier()).isEqualTo(plain.amplifier() + 1);
    assertThat(hidden.durationTicks()).isEqualTo((int) Math.round(plain.durationTicks() * 1.25D));
  }

  @Test
  void theTopLevelDoublesIt() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    EffectInstance plain = regeneration(false);

    assertThat(regeneration(true).durationTicks()).isEqualTo(plain.durationTicks() * 2);
  }

  @Test
  void seenRegenerationStaysAsBloodFrenzyMadeIt() {
    EffectInstance without = regeneration(true);
    hunter.relearn(AbilitySlot.THIRD, 3);

    assertThat(regeneration(false).amplifier()).isEqualTo(without.amplifier());
  }

  @Test
  void aSneakingHitIsBoosted() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    EffectInstance plain = regeneration(false);

    hunter.bench.player.setSneaking(true);
    EffectInstance crouched = regeneration(false);

    assertThat(crouched.amplifier()).isEqualTo(plain.amplifier() + 1);
  }

  @Test
  void aVisibleSneakingHitNeedsNoInvisibility() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    EffectInstance plain = regeneration(false);
    hunter.bench.player.setSneaking(true);

    EffectInstance crouched = regeneration(false);

    assertThat(hunter.bench.player.isInvisible()).isFalse();
    assertThat(crouched.durationTicks()).isEqualTo(plain.durationTicks() * 2);
  }

  @Test
  void aHitDuringBoostedRegenerationAddsNothing() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    hunter.bench.player.setSneaking(true);
    EffectInstance boosted = regeneration(false);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.bench.player.effect(HunterKit.REGENERATION).amplifier()).isEqualTo(boosted.amplifier());
  }

  @Test
  void aVeiledHitIsBoosted() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    EffectInstance plain = regeneration(false);
    hunter.bench.player.removeEffect(HunterKit.REGENERATION);
    hunter.bench.player.removeEffect(Id.minecraft("hunger"));
    hunter.bench.player.addEffect(EffectInstance.of(HunterInvis.cloak(), 200, 0));

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.bench.player.effect(HunterKit.REGENERATION).amplifier()).isEqualTo(plain.amplifier() + 1);
  }

  private EffectInstance regeneration(boolean hidden) {
    hunter.bench.player.removeEffect(HunterKit.REGENERATION);
    hunter.bench.player.removeEffect(Id.minecraft("hunger"));
    hunter.bench.player.removeEffect(HunterKit.INVISIBILITY);
    hunter.bench.player.setInvisible(hidden);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    return hunter.bench.player.effect(HunterKit.REGENERATION);
  }
}
