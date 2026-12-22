package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterJumpBoost;
import art.arcane.adapt.content.adaptation.hunter.HunterLuck;
import art.arcane.adapt.content.adaptation.hunter.HunterResistance;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stealth leading Hunter, second ability: Borrowed Bruises turns each mob hit on your decoy into a hit on you for Hunter's Struck boons. */
class BorrowedBruisesTest {
  private static final Id HUNGER = Id.minecraft("hunger");
  private static final Id RESISTANCE = Id.minecraft("resistance");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillHunter.class));
    bench.player.setFoodLevel(20);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMobHitOnTheDecoyStartsBloodFrenzyOnYou() {
    bench.ability("stealth", "hunter", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "hunter", AbilitySlot.SECOND, BorrowedBruises.class)).isNotNull();
    bench.upgrade("hunter", BloodFrenzy.class, 1);
    double before = bench.player.attributeValue(Attributes.ATTACK_DAMAGE);

    PairTests.strike(bench, PairTests.mob(bench), PairTests.decoy(bench), 4D);

    assertThat(bench.player.attributeValue(Attributes.ATTACK_DAMAGE)).isGreaterThan(before);
    assertThat(bench.player.health()).as("nothing touched you").isEqualTo(bench.player.maxHealth());
  }

  @Test
  void theFrenzyGrowsWithTheLevel() {
    double first = gainAt(1);
    stop();
    start();
    double third = gainAt(3);

    assertThat(first).isGreaterThan(0D);
    assertThat(third / first).isCloseTo(1D / 0.6D, within(0.02D));
  }

  @Test
  void aRunningFrenzyIsNotRefreshed() {
    bench.ability("stealth", "hunter", AbilitySlot.SECOND, 3);
    BloodFrenzy frenzy = bench.upgrade("hunter", BloodFrenzy.class, 1);
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob mob = PairTests.mob(bench);
    PairTests.strike(bench, mob, decoy, 4D);
    long until = frenzy.activeUntil(bench.player);
    double struck = bench.player.attributeValue(Attributes.ATTACK_DAMAGE);

    bench.advance(10);
    PairTests.strike(bench, mob, decoy, 4D);

    assertThat(until).isPositive();
    assertThat(frenzy.activeUntil(bench.player)).isEqualTo(until);
    assertThat(bench.player.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(struck);
  }

  @Test
  void theHungerCostIsHalved() {
    bench.ability("stealth", "hunter", AbilitySlot.SECOND, 3);
    bench.upgrade("hunter", BloodFrenzy.class, 1);

    PairTests.strike(bench, PairTests.mob(bench), PairTests.decoy(bench), 4D);
    bench.advance(2);

    EffectInstance hunger = bench.player.effect(HUNGER);
    assertThat(hunger).isNotNull();
    assertThat(hunger.durationTicks()).as("half of 50 ticks at level 1").isEqualTo(25);
  }

  @Test
  void keptResistanceFiresUnderItsOwnRules() {
    bench.ability("stealth", "hunter", AbilitySlot.SECOND, 1);
    bench.profile.getData().getSkillLine("hunter").setAdaptation(bench.registry.getAdaptation(HunterResistance.ID), 1);
    bench.profile.getData().getSkillLine("hunter").setAdaptation(bench.registry.getAdaptation(HunterJumpBoost.ID), 1);
    bench.profile.getData().getSkillLine("hunter").setAdaptation(bench.registry.getAdaptation(HunterLuck.ID), 1);

    PairTests.strike(bench, PairTests.mob(bench), PairTests.decoy(bench), 4D);

    assertThat(bench.player.hasEffect(RESISTANCE)).isTrue();
  }

  @Test
  void aPlayerHittingTheDecoyDoesNothing() {
    bench.ability("stealth", "hunter", AbilitySlot.SECOND, 3);
    bench.upgrade("hunter", BloodFrenzy.class, 1);
    double before = bench.player.attributeValue(Attributes.ATTACK_DAMAGE);
    FakeLiving decoy = PairTests.decoy(bench);

    PairTests.strike(bench, bench.player, decoy, 4D);

    assertThat(bench.player.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(before);
    assertThat(bench.player.hasEffect(HUNGER)).isFalse();
  }

  @Test
  void withoutBloodFrenzyOrBoonsTheDecoyGivesNothing() {
    bench.ability("stealth", "hunter", AbilitySlot.SECOND, 3);
    double before = bench.player.attributeValue(Attributes.ATTACK_DAMAGE);

    PairTests.strike(bench, PairTests.mob(bench), PairTests.decoy(bench), 4D);

    assertThat(bench.player.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(before);
  }

  private double gainAt(int level) {
    bench.ability("stealth", "hunter", AbilitySlot.SECOND, level);
    bench.upgrade("hunter", BloodFrenzy.class, 1);
    double before = bench.player.attributeValue(Attributes.ATTACK_DAMAGE);
    PairTests.strike(bench, PairTests.mob(bench), PairTests.decoy(bench), 4D);
    return bench.player.attributeValue(Attributes.ATTACK_DAMAGE) - before;
  }
}
