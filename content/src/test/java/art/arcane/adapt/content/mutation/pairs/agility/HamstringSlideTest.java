package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.RecordingFx;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Trag Oul, second ability: Hamstring Slide curses the mobs a slide passes. */
class HamstringSlideTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSlideCursesTheMobsItPasses() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    AgilityParents.slide(bench);

    assertThat(zombie.effect(Id.minecraft("weakness")).durationTicks()).isEqualTo(40);
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void aSlidePastNothingCursesNothing() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 6.5D, 6.5D);

    AgilityParents.slide(bench);

    assertThat(zombie.hasEffect(Id.minecraft("weakness"))).isFalse();
  }

  @Test
  void theLimpRidesTheMobAndTheVanillaSwirlStaysOff() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    AgilityEffects effects = AgilityEffects.watch(bench);

    AgilityParents.slide(bench);

    assertThat(effects.attached("hamstring_limp")).singleElement()
        .satisfies((AdaptEffectEvent limp) -> assertThat(limp.entity()).isSameAs(zombie));
    assertThat(effects.cues("hamstring")).singleElement()
        .satisfies((AdaptEffectEvent cue) -> assertThat(cue.args().number("height", 0D)).isPositive());
    assertThat(zombie.effect(Id.minecraft("weakness")).particles()).isFalse();
    assertThat(zombie.effect(Id.minecraft("slowness")).particles()).isFalse();
    assertThat(bench.platform.fx().particles()).noneMatch((RecordingFx.Particle p) -> p.spec().type().path().equals("sculk_soul"));
  }

  @Test
  void aRecoveryJumpTakesHalfTheHitBackOverThreeSeconds() {
    learn(3);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
    AgilityMob mob = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    bench.player.setHealth(10D);
    AgilityParents.struck(bench, mob);
    AgilityParents.jump(bench);
    bench.advance(5);
    assertThat(mob.damageTaken()).isBetween(0.01D, 0.5D);
    bench.advance(60);
    assertThat(mob.damageTaken()).isCloseTo(1.5D, within(0.001D));
    assertThat(bench.player.health()).isCloseTo(11.5D, within(0.001D));
  }

  private void learn(int level) {
    bench.ability("agility", "tragoul", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
