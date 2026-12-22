package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Blocking, second ability: Standing Shade swings your weapon's damage while the shield is up. */
class StandingShadeTest {
  private static final double ATTACK = 8D;
  private static final double EPS = 1.0E-6D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillBlocking.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("chronos", "blocking", AbilitySlot.SECOND, level);
    bench.handler("chronos", "blocking", AbilitySlot.SECOND, StandingShade.class);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, ATTACK);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250));
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  private void raise() {
    bench.player.setBlocking(true);
  }

  private void swing(FakeLiving target, double damage, boolean critical) {
    bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), damage, critical,
        FinalDamage.IDENTITY));
  }

  /** A creature well out of the shade's reach for the real hit to land on, so only shade damage reaches the others. */
  private FakeLiving dummy() {
    return MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 24D);
  }

  private FakeLiving ahead(double z) {
    return MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, z);
  }

  private void pass(int ticks) {
    for (int tick = 0; tick < ticks; tick++) {
      clock.advance(50L);
      bench.advance(1);
    }
  }

  @Test
  void shadeUsesWeaponAttributeNotLastDamage() {
    learn(1);
    FakeLiving foe = ahead(2.5D);
    swing(dummy(), 3D, false);
    raise();

    pass(20);

    assertThat(foe.damageTaken()).isCloseTo(ATTACK * 0.3D, within(EPS));
  }

  @Test
  void aCritOrSmashIsNotRepeated() {
    learn(1);
    FakeLiving foe = ahead(2.5D);
    swing(dummy(), 48D, true);
    raise();

    pass(20);

    assertThat(foe.damageTaken()).isCloseTo(ATTACK * 0.3D, within(EPS));
  }

  @Test
  void theTopLevelSwingsAtHalf() {
    learn(3);
    FakeLiving foe = ahead(2.5D);
    swing(dummy(), 3D, false);
    raise();

    pass(20);

    assertThat(foe.damageTaken()).isCloseTo(ATTACK * 0.5D, within(EPS));
  }

  @Test
  void damageEnchantsAddBeforeTheShare() {
    learn(1);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 5));
    FakeLiving foe = ahead(2.5D);
    swing(dummy(), 3D, false);
    raise();

    pass(20);

    assertThat(foe.damageTaken()).isCloseTo((ATTACK + 3D) * 0.3D, within(EPS));
  }

  @Test
  void shadeHitsDoNotTriggerTemporalEchoOrTouchStacks() {
    learn(1);
    FakeLiving foe = ahead(2.5D);
    swing(dummy(), 3D, false);
    raise();

    pass(60);

    assertThat(foe.damageTaken()).isCloseTo(ATTACK * 0.3D * 3D, within(EPS));
  }

  @Test
  void nothingSwingsWithoutARealHit() {
    learn(3);
    FakeLiving foe = ahead(2.5D);
    raise();

    pass(40);

    assertThat(foe.damageTaken()).isZero();
  }

  @Test
  void nothingSwingsWithTheShieldDown() {
    learn(3);
    FakeLiving foe = ahead(2.5D);
    swing(dummy(), 3D, false);

    pass(40);

    assertThat(foe.damageTaken()).isZero();
  }

  @Test
  void anEnemyBehindOrBeyondReachIsNotStruck() {
    learn(3);
    FakeLiving front = ahead(2.5D);
    swing(dummy(), 3D, false);
    FakeLiving behind = ahead(-2.5D);
    FakeLiving far = ahead(6.5D);
    raise();

    pass(20);

    assertThat(behind.damageTaken()).isZero();
    assertThat(far.damageTaken()).isZero();
    assertThat(front.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void theNearestEnemyInTheConeTakesTheSwing() {
    learn(3);
    FakeLiving near = ahead(1.5D);
    FakeLiving further = ahead(3D);
    swing(dummy(), 3D, false);
    raise();

    pass(20);

    assertThat(near.damageTaken()).isCloseTo(ATTACK * 0.5D, within(EPS));
    assertThat(further.damageTaken()).isZero();
  }

  @Test
  void farmedOrPassiveCreaturesAreLeftAlone() {
    learn(3);
    FakeLiving cow = new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 0.5D, SignatureBench.Y, 1.5D));
    bench.world.add(cow);
    FakeLiving foe = ahead(2.5D);
    swing(dummy(), 3D, false);
    raise();

    pass(20);

    assertThat(cow.damageTaken()).isZero();
    assertThat(foe.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void playersTakeHalf() {
    learn(3);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    FakeLiving foe = ahead(6D);
    swing(dummy(), 3D, false);
    raise();

    pass(20);

    assertThat(rival.damageTaken()).isCloseTo(ATTACK * 0.5D * 0.5D, within(EPS));
  }

  @Test
  void aTeammateIsNotStruck() {
    learn(3);
    FakePlayer mate = bench.platform.player("Mate", 0.5D, SignatureBench.Y, 2.5D);
    bench.player.addTeammate(mate);
    FakeLiving foe = ahead(6D);
    swing(dummy(), 3D, false);
    raise();

    pass(20);

    assertThat(mate.damageTaken()).isZero();
  }

  @Test
  void shadeHitsDoNotRefreshTheRealHitWindow() {
    learn(1);
    FakeLiving foe = ahead(2.5D);
    swing(dummy(), 3D, false);
    raise();

    pass(6 * 20);
    double sixSeconds = foe.damageTaken();
    pass(4 * 20);

    assertThat(sixSeconds).isGreaterThan(0D);
    assertThat(foe.damageTaken()).isCloseTo(sixSeconds, within(EPS));
  }

  @Test
  void stopsSixSecondsAfterTheLastRealHit() {
    learn(1);
    FakeLiving foe = ahead(2.5D);
    swing(dummy(), 3D, false);
    raise();
    pass(5 * 20);
    swing(dummy(), 3D, false);
    pass(3 * 20);
    double heldOn = foe.damageTaken();

    pass(8 * 20);

    assertThat(heldOn).isGreaterThan(ATTACK * 0.3D * 5D);
    assertThat(foe.damageTaken()).isLessThanOrEqualTo(ATTACK * 0.3D * 11D + EPS);
  }

  @Test
  void shadeDamageIsAbilityDamageNoOnHitEffectReads() {
    learn(1);
    boolean[] dealing = {false, false};
    FakeLiving foe = new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, 0.5D, SignatureBench.Y, 2.5D)) {
      @Override
      public void damage(double amount, EntityRef source) {
        dealing[0] = true;
        dealing[1] = AbilityDamage.dealing();
        super.damage(amount, source);
      }
    };
    foe.trait(EntityTrait.ENEMY);
    bench.world.add(foe);
    swing(dummy(), 3D, false);
    raise();

    pass(20);

    assertThat(dealing[0]).isTrue();
    assertThat(dealing[1]).isTrue();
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
