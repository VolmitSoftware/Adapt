package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeHardening;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeStoneSkin;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Pickaxe, second ability: Shed Stone. */
class ShedStoneTest {
  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "pickaxe", SkillPickaxes.class);
  }

  @AfterEach
  void stop() {
    PickaxeStoneSkin.spend(k.bench.player);
    k.close();
  }

  @Test
  void releasingTheStanceSpendsAllTiersAndHurtsAndThrowsAFoe() {
    learn(1);
    int tiers = skin(3);
    FakeLiving foe = k.zombie(0.5D, 2.5D);

    stance(12);

    assertThat(tiers).isPositive();
    assertThat(foe.damageTaken()).isCloseTo(3D * tiers, within(1.0E-6D));
    assertThat(foe.velocity().y()).isGreaterThan(0D);
    assertThat(foe.velocity().z()).isGreaterThan(0D);
    assertThat(PickaxeStoneSkin.tier(k.bench.player)).isZero();
  }

  @Test
  void eachTierLeavesTwoAbsorptionUpToTheCap() {
    learn(1);
    int tiers = skin(3);

    stance(12);

    assertThat(k.bench.player.absorption()).isCloseTo(Math.min(4D, 2D * tiers), within(1.0E-6D));
  }

  @Test
  void aHigherLevelReachesFartherAndHitsHarder() {
    learn(3);
    int tiers = skin(3);
    FakeLiving far = k.zombie(0.5D, 5D);

    stance(12);

    assertThat(far.damageTaken()).isCloseTo(5D * tiers, within(1.0E-6D));
    assertThat(k.bench.player.absorption()).isCloseTo(Math.min(8D, 2D * tiers), within(1.0E-6D));
  }

  @Test
  void aFoeBeyondTheRadiusIsLeftAlone() {
    learn(1);
    skin(3);
    FakeLiving far = k.zombie(0.5D, 5.5D);

    stance(12);

    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void playersTakeHalfAtMostEight() {
    learn(3);
    int tiers = skin(3);
    FakePlayer rival = k.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2D);

    stance(12);

    assertThat(rival.damageTaken()).isCloseTo(Math.min(5D * tiers * 0.5D, 8D), within(1.0E-6D));
  }

  @Test
  void aStanceUnderHalfASecondDoesNothing() {
    learn(1);
    skin(3);
    FakeLiving foe = k.zombie(0.5D, 2.5D);

    stance(5);

    assertThat(foe.damageTaken()).isZero();
    assertThat(PickaxeStoneSkin.tier(k.bench.player)).isPositive();
  }

  @Test
  void withoutStoneSkinNothingHappens() {
    learn(1);
    FakeLiving foe = k.zombie(0.5D, 2.5D);

    stance(12);

    assertThat(foe.damageTaken()).isZero();
    assertThat(k.bench.player.absorption()).isZero();
  }

  @Test
  void theBurstWaitsOutItsCooldown() {
    learn(1);
    skin(3);
    FakeLiving foe = k.zombie(0.5D, 2.5D);
    stance(12);
    double first = foe.damageTaken();
    skin(3);

    stance(12);

    assertThat(foe.damageTaken()).isCloseTo(first, within(1.0E-6D));
    assertThat(PickaxeStoneSkin.tier(k.bench.player)).isPositive();
  }

  @Test
  void theAbsorptionLapsesAfterEightSeconds() {
    learn(1);
    skin(3);
    stance(12);

    k.bench.advance(161);

    assertThat(k.bench.player.absorption()).isZero();
  }

  private void learn(int level) {
    k.learn(AbilitySlot.SECOND, level, ShedStone.class);
    k.bench.upgrade("pickaxe", EternalPick.class, 1);
  }

  /** Gives the player live Stone Skin of {@code tiers} through Eternal Pick and returns the tier it reads. */
  private int skin(int tiers) {
    EternalPick pick = (EternalPick) k.bench.registry.getAdaptation(EternalPick.ID);
    pick.hardening.stacks.put(k.bench.player.uuid(),
        new PickaxeHardening.StackState(tiers * 4, System.currentTimeMillis() + 60_000L));
    PickaxeHardening.resist(k.bench.player, tiers, 200);
    return PickaxeStoneSkin.tier(k.bench.player);
  }

  /** Sneaks with Heavy Frame's stance on, holds it for {@code ticks}, then releases. */
  private void stance(int ticks) {
    k.brace();
    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, true));
    k.bench.advance(ticks);
    k.bench.player.setSneaking(false);
    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, false));
    k.bench.advance(2);
  }
}
