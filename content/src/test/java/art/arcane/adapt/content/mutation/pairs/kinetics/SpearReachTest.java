package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.adaptation.kinetics.SpearReach;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Reach a Kinetics ability adds to a spear, which vanilla does not read for a jab. */
class SpearReachTest {
  /** Front of a zombie standing 5.3 blocks ahead, past the spear's 4.5 and inside 4.5 + 1.75. */
  private static final double FAR = 5.9D;

  @TempDir
  Path data;

  private KineticsBench k;
  private FakePlayer p;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "blocking", SkillBlocking.class);
    p = k.bench.player;
    k.holdSpear();
    p.setAttributeBase(Attributes.ATTACK_DAMAGE, 6D);
    p.setAttributeBase(Attributes.ENTITY_INTERACTION_RANGE, 3D);
    p.attackStrength(0F, true);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aJabStrikesPastTheSpearWithTheAddedReach() {
    reach(1.75D);
    FakeLiving far = k.zombie(0.5D, FAR);

    jab();

    assertThat(far.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void theSameDamageLandsWhereTheChargeCannotBeSet() {
    reach(1.75D);
    p.attackStrength(0F, false);
    FakeLiving far = k.zombie(0.5D, FAR);

    jab();

    assertThat(far.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void withoutAddedReachNothingPastTheSpearIsStruck() {
    FakeLiving far = k.zombie(0.5D, FAR);

    jab();

    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void vanillaKeepsTheTargetsInsideTheSpearsOwnReach() {
    reach(1.75D);
    FakeLiving near = k.zombie(0.5D, 3.5D);
    FakeLiving far = k.zombie(0.5D, FAR);

    jab();

    assertThat(near.damageTaken()).isZero();
    assertThat(far.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void aTargetTheJabAlreadyHitIsNotStruckTwice() {
    reach(1.75D);
    FakeLiving far = k.zombie(0.5D, FAR);
    k.bench.adapt.post(k.damage(far, "player_attack", 6D));

    jab();

    assertThat(p.attacked()).isEmpty();
  }

  @Test
  void aSwingThatIsNoJabReachesNothing() {
    reach(1.75D);
    p.attackStrength(1F, true);
    FakeLiving far = k.zombie(0.5D, FAR);

    jab();

    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void onlySpearsAreExtended() {
    reach(1.75D);
    p.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving far = k.zombie(0.5D, FAR);

    jab();

    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void creativeReachIsNoBonus() {
    p.setGameMode(GameMode.CREATIVE);
    reach(2D);

    assertThat(SpearReach.bonus(p)).isZero();
    assertThat(SpearReach.range(p)).isCloseTo(6.5D, within(1.0E-9D));
  }

  private void reach(double added) {
    k.addReach(added);
  }

  private void jab() {
    k.bench.adapt.post(new PlayerAnimationEvent(p, PlayerAnimationEvent.Animation.ARM_SWING));
    k.bench.advance(1);
  }
}
