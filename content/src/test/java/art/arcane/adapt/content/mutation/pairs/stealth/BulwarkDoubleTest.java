package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stealth leading Blocking, first ability: Bulwark Double returns shots, counters melee and stands longer. */
class BulwarkDoubleTest {
  private static final double EPS = 1.0E-9D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillBlocking.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving ready(int level) {
    bench.ability("stealth", "blocking", AbilitySlot.FIRST, level);
    assertThat(bench.handler("stealth", "blocking", AbilitySlot.FIRST, BulwarkDouble.class)).isNotNull();
    bench.player.inventory().addItem(FakeItem.tool("shield", 336));
    bench.player.moveTo(bench.player.location().withRotation(-90F, 0F));
    return PairTests.decoy(bench);
  }

  private FakeProjectile returned() {
    return bench.world.entities().stream().filter(FakeProjectile.class::isInstance).map(FakeProjectile.class::cast)
        .filter((FakeProjectile arrow) -> arrow.shooter() == null && arrow.velocity().x() > 0D).findFirst().orElse(null);
  }

  private void shoot(StealthPairMob shooter, FakeLiving target) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 4.5D, SignatureBench.Y + 1D, 0.5D)));
    arrow.setShooter(shooter);
    bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 5D, false, FinalDamage.IDENTITY));
  }

  private double returnedDamage(StealthPairMob skeleton) {
    FakeProjectile back = returned();
    assertThat(back).as("a returned arrow").isNotNull();
    return bench.adapt.post(new EntityDamageByEntityEvent(skeleton, back, null, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 5D, false, FinalDamage.IDENTITY)).damage();
  }

  @Test
  void anArrowHittingTheDecoyFliesBackAtItsShooterForFullDamageAtLevelOne() {
    FakeLiving decoy = ready(1);
    StealthPairMob skeleton = StealthPairMob.at(bench.world, 8.5D, SignatureBench.Y, 0.5D, "skeleton");

    shoot(skeleton, decoy);

    assertThat(skeleton.damageTaken()).as("no damage before impact").isZero();
    assertThat(returned()).isNotNull();
    assertThat(returned().velocity().x()).isPositive();
    assertThat(returnedDamage(skeleton)).isCloseTo(5D, within(EPS));
  }

  @Test
  void theReturnedArrowScalesWithTheLevel() {
    FakeLiving decoy = ready(3);
    StealthPairMob skeleton = StealthPairMob.at(bench.world, 8.5D, SignatureBench.Y, 0.5D, "skeleton");

    shoot(skeleton, decoy);

    assertThat(returnedDamage(skeleton)).isCloseTo(7.5D, within(EPS));
  }

  @Test
  void aReturnedArrowIsNeverReflectedAgain() {
    FakeLiving decoy = ready(1);
    StealthPairMob skeleton = StealthPairMob.at(bench.world, 8.5D, SignatureBench.Y, 0.5D, "skeleton");
    shoot(skeleton, decoy);
    FakeProjectile back = returned();

    bench.adapt.post(new EntityDamageByEntityEvent(decoy, back, null, DamageCause.PROJECTILE, Id.minecraft("arrow"), 5D,
        false, FinalDamage.IDENTITY));

    assertThat(bench.world.entities().stream().filter(FakeProjectile.class::isInstance).filter((EntityRef entity) -> entity.isValid())
        .count()).as("still only the one returned arrow").isEqualTo(1L);
  }

  @Test
  void aMeleeHitOnTheDecoyIsCounteredForHalfItsDamageAtLevelOne() {
    FakeLiving decoy = ready(1);
    StealthPairMob mob = PairTests.mob(bench);

    PairTests.strike(bench, mob, decoy, 6D);
    bench.advance(1);

    assertThat(mob.damageTaken()).isCloseTo(3D, within(EPS));
    assertThat(mob.velocity().y()).isPositive();
  }

  @Test
  void theCounterScalesWithTheLevel() {
    FakeLiving decoy = ready(3);
    StealthPairMob mob = PairTests.mob(bench);

    PairTests.strike(bench, mob, decoy, 6D);
    bench.advance(1);

    assertThat(mob.damageTaken()).isCloseTo(6D, within(EPS));
  }

  @Test
  void anAxeGetsPastTheShieldAndIsNotCountered() {
    FakeLiving decoy = ready(1);
    StealthPairMob mob = PairTests.mob(bench);
    mob.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_axe", 250));

    PairTests.strike(bench, mob, decoy, 6D);
    bench.advance(1);

    assertThat(mob.damageTaken()).isZero();
  }

  @Test
  void attacksFromBehindAreNotAnsweredAndBankNoLife() {
    bench.ability("stealth", "blocking", AbilitySlot.FIRST, 3);
    bench.player.inventory().addItem(FakeItem.tool("shield", 336));
    bench.player.moveTo(bench.player.location().withRotation(90F, 0F));
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob skeleton = StealthPairMob.at(bench.world, 4.5D, SignatureBench.Y, 0.5D, "skeleton");
    StealthPairMob mob = PairTests.mob(bench);

    shoot(skeleton, decoy);
    PairTests.strike(bench, mob, decoy, 6D);
    bench.advance(1);

    assertThat(returned()).isNull();
    assertThat(mob.damageTaken()).isZero();
  }

  @Test
  void withoutAShieldInTheInventoryTheDecoyAnswersNothing() {
    bench.ability("stealth", "blocking", AbilitySlot.FIRST, 3);
    bench.player.moveTo(bench.player.location().withRotation(-90F, 0F));
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob mob = PairTests.mob(bench);

    PairTests.strike(bench, mob, decoy, 6D);
    bench.advance(1);

    assertThat(mob.damageTaken()).isZero();
  }

  @Test
  void eachBlockedHitAddsASecondOfLifeUpToTheCap() {
    FakeLiving decoy = ready(1);
    StealthShadowDecoy decoys = StealthKit.decoys();
    int base = DecoyTime.ticks(bench.player);
    for (int hit = 0; hit < 10; hit++) {
      PairTests.strike(bench, StealthPairMob.at(bench.world, 2.5D, SignatureBench.Y, 0.5D), decoy, 3D);
    }
    bench.advance(1);

    clock.advance((base + 100L) * 50L);
    assertThat(decoys.hasActiveDecoy(bench.player.uuid())).as("base life plus five blocked hits").isTrue();
    clock.advance(40L * 50L);
    assertThat(decoys.hasActiveDecoy(bench.player.uuid())).as("capped at six seconds").isFalse();
  }

  @Test
  void aReturnedShotShowsItsCueAndTheThread() {
    FakeLiving decoy = ready(1);
    List<AdaptEffectEvent> cues = StealthCueLog.cues(bench, "bulwark_double");
    StealthPairMob skeleton = StealthPairMob.at(bench.world, 8.5D, SignatureBench.Y, 0.5D, "skeleton");

    shoot(skeleton, decoy);

    assertThat(cues).singleElement().satisfies((AdaptEffectEvent event) ->
        assertThat(event.args().flag("shot")).isTrue());
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
