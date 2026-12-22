package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Kinetics, second ability: Gravity Well pulls the mobs around a mace smash into the crater. */
class GravityWellTest {
  private static final double FALL = 6D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level, int density) {
    bench.ability("enchanting", "kinetics", AbilitySlot.SECOND, level);
    assertThat(bench.handler("enchanting", "kinetics", AbilitySlot.SECOND, GravityWell.class)).isNotNull();
    bench.player.holding(FakeItem.tool("mace", 500).enchant("density", density));
  }

  private TestMob mob(double x, double z) {
    return TestMob.spawn(bench.platform, "zombie", x, z);
  }

  /** The bench player smashes {@code target} with the mace in hand after falling {@link #FALL} blocks. */
  private void smash(LivingRef target) {
    bench.player.setFallDistance((float) FALL);
    bench.kit.hit(bench.player, (art.arcane.adapt.testkit.FakeLiving) target, 6D, false);
    bench.adapt.post(new EntityAttemptSmashAttackEvent(bench.player, target, bench.player.inventory().mainHand(), true,
        UseResult.DEFAULT));
    bench.advance(6);
  }

  @Test
  void theRadiusIsTwoBlocksPerDensityLevel() {
    learn(1, 2);
    TestMob target = mob(0.5D, 2D);
    TestMob inside = mob(0.5D, 5.5D);
    TestMob outside = mob(0.5D, 7D);

    smash(target);

    assertThat(Roots.rooted(inside)).isTrue();
    assertThat(Roots.rooted(outside)).isFalse();
  }

  @Test
  void aMobIsPulledTowardTheCraterBeforeItIsHeld() {
    learn(1, 5);
    TestMob target = mob(0.5D, 2D);
    TestMob far = mob(0.5D, 8D);
    bench.player.setFallDistance((float) FALL);
    bench.kit.hit(bench.player, target, 6D, false);
    bench.adapt.post(new EntityAttemptSmashAttackEvent(bench.player, target, bench.player.inventory().mainHand(), true,
        UseResult.DEFAULT));

    bench.advance(1);

    Vec3 toward = far.velocity();
    assertThat(toward.z()).isLessThan(0D);
  }

  @Test
  void heldMobsStayHeldForTheHoldTimeThenRelease() {
    learn(1, 5);
    TestMob target = mob(0.5D, 2D);
    TestMob pack = mob(0.5D, 6D);

    smash(target);
    assertThat(Roots.rooted(pack)).isTrue();
    assertThat(Roots.dazed(pack)).isTrue();

    bench.advance(30);
    assertThat(Roots.rooted(pack)).isFalse();
  }

  @Test
  void theHoldGrowsWithTheLevel() {
    learn(3, 5);
    TestMob target = mob(0.5D, 2D);
    TestMob pack = mob(0.5D, 6D);

    smash(target);
    bench.advance(20);

    assertThat(Roots.rooted(pack)).isTrue();
  }

  @Test
  void aMobWaitsFourSecondsBeforeItCanBePulledAgain() {
    learn(1, 5);
    TestMob target = mob(0.5D, 2D);
    TestMob pack = mob(0.5D, 6D);
    smash(target);
    bench.advance(40);
    assertThat(Roots.rooted(pack)).isFalse();

    smash(target);
    assertThat(Roots.rooted(pack)).isFalse();

    bench.advance(80);
    smash(target);
    assertThat(Roots.rooted(pack)).isTrue();
  }

  @Test
  void aWallBetweenTheCraterAndAMobStopsThePull() {
    learn(1, 5);
    TestMob target = mob(0.5D, 2D);
    TestMob behind = mob(0.5D, 8D);
    for (int y = SignatureBench.Y; y < SignatureBench.Y + 3; y++) {
      bench.world.set(0, y, 5, "stone");
      bench.world.set(1, y, 5, "stone");
    }

    smash(target);

    assertThat(Roots.rooted(behind)).isFalse();
  }

  @Test
  void playersAndBossesAreNotPulled() {
    learn(1, 5);
    TestMob target = mob(0.5D, 2D);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 5D);
    TestMob warden = TestMob.spawn(bench.platform, "warden", 0.5D, 6D);

    smash(target);

    assertThat(Roots.rooted(rival)).isFalse();
    assertThat(Roots.rooted(warden)).isFalse();
  }

  @Test
  void breachKeepsItsArmorCutOnTheHeldPack() {
    bench.ability("enchanting", "kinetics", AbilitySlot.SECOND, 1);
    bench.player.holding(FakeItem.tool("mace", 500).enchant("density", 5).enchant("breach", 4));
    TestMob target = mob(0.5D, 2D);
    TestMob pack = mob(0.5D, 6D);
    pack.setAttributeBase(Attributes.ARMOR, 10D);

    smash(target);

    assertThat(pack.attributeValue(Attributes.ARMOR)).isCloseTo(10D * (1D - EnchantBoost.breachShare(4)), within(1.0E-6D));
  }

  @Test
  void theTopLevelHurtsHeldMobsForAShareOfTheDensityBonus() {
    learn(3, 5);
    TestMob target = mob(0.5D, 2D);
    TestMob pack = mob(0.5D, 6D);

    smash(target);

    assertThat(pack.damageTaken()).isCloseTo(0.2D * EnchantBoost.densityBonus(5, FALL), within(1.0E-6D));
  }

  @Test
  void lowerLevelsDealNoShare() {
    learn(2, 5);
    TestMob target = mob(0.5D, 2D);
    TestMob pack = mob(0.5D, 6D);

    smash(target);

    assertThat(pack.damageTaken()).isZero();
  }

  @Test
  void aMaceWithoutDensityPullsNothing() {
    learn(3, 5);
    bench.player.holding(FakeItem.tool("mace", 500));
    TestMob target = mob(0.5D, 2D);
    TestMob pack = mob(0.5D, 6D);

    smash(target);

    assertThat(Roots.rooted(pack)).isFalse();
  }
}
