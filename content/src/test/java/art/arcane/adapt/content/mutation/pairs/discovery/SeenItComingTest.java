package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.InsightReads;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Discovery leading Chronos, second ability: Seen It Coming delays a read mob's swings and slows its shots. */
class SeenItComingTest {
  private static final long HOLD = 500L;
  private static final long SECOND = 1_000L;
  private static final Id MOB_ATTACK = Id.minecraft("mob_attack");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillChronos.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aReadZombiesSecondSwingInsideTheStretchedIntervalIsCancelled() {
    SeenItComing ability = learn(1);
    FakeLiving zombie = zombie(2.5D);
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "seen_it_coming");
    read(zombie);

    assertThat(swing(zombie, MOB_ATTACK).isCancelled()).isFalse();
    clock.advance(1_100L);
    assertThat(swing(zombie, MOB_ATTACK).isCancelled()).isTrue();
    assertThat(cues).isNotEmpty();
    clock.advance(500L);
    assertThat(swing(zombie, MOB_ATTACK).isCancelled()).isFalse();
    assertThat(ability.factor(zombie, 1)).isEqualTo(1.5D);
  }

  @Test
  void anUnreadZombieSwingsAtItsNormalRate() {
    learn(1);
    FakeLiving zombie = zombie(2.5D);

    assertThat(swing(zombie, MOB_ATTACK).isCancelled()).isFalse();
    clock.advance(300L);
    assertThat(swing(zombie, MOB_ATTACK).isCancelled()).isFalse();
  }

  @Test
  void aReadCreepersExplosionIsNeverCancelled() {
    learn(1);
    FakeLiving creeper = mob("creeper", 2.5D);
    read(creeper);

    assertThat(swing(creeper, Id.minecraft("explosion")).isCancelled()).isFalse();
    assertThat(swing(creeper, Id.minecraft("explosion")).isCancelled()).isFalse();
  }

  @Test
  void aReadEvokersFangDamageIsNeverCancelled() {
    learn(1);
    FakeLiving evoker = mob("evoker", 2.5D);
    read(evoker);
    FakeLiving fangs = mob("evoker_fangs", 1.5D);

    assertThat(damage(fangs, evoker, Id.minecraft("indirect_magic"), 6D).isCancelled()).isFalse();
    assertThat(damage(fangs, evoker, Id.minecraft("indirect_magic"), 6D).isCancelled()).isFalse();
    assertThat(swing(evoker, Id.minecraft("indirect_magic")).isCancelled()).isFalse();
    assertThat(swing(evoker, Id.minecraft("indirect_magic")).isCancelled()).isFalse();
  }

  @Test
  void aReadRavagersRoarIsNeverCancelledButItsBiteIs() {
    learn(1);
    FakeLiving ravager = mob("ravager", 2.5D);
    read(ravager);

    assertThat(damage(ravager, ravager, MOB_ATTACK, 6D).isCancelled()).isFalse();
    assertThat(damage(ravager, ravager, MOB_ATTACK, 6D).isCancelled()).isFalse();

    assertThat(damage(ravager, ravager, MOB_ATTACK, 12D).isCancelled()).isFalse();
    clock.advance(500L);
    assertThat(damage(ravager, ravager, MOB_ATTACK, 12D).isCancelled()).isTrue();
  }

  @Test
  void aSlowedSkeletonsArrowFliesAtTheFactorAndHitsAsHardAsAFastOne() {
    SeenItComing ability = learn(1);
    FakeLiving skeleton = mob("skeleton", 10.5D);
    read(skeleton);

    FakeProjectile slowed = shoot(skeleton, new Vec3(-3D, 0D, 0D));

    assertThat(slowed.velocity().length()).isCloseTo(3D * 0.7D, within(1.0E-9D));
    assertThat(slowed.velocity().length() * slowed.damage()).isCloseTo(3D * 2D, within(1.0E-9D));
    assertThat(ability.speed(skeleton, 1)).isEqualTo(0.7D);
  }

  @Test
  void anArrowFlyingAwayFromTheReaderIsLeftAlone() {
    learn(1);
    FakeLiving skeleton = mob("skeleton", 10.5D);
    read(skeleton);

    FakeProjectile away = shoot(skeleton, new Vec3(3D, 0D, 0D));

    assertThat(away.velocity().length()).isCloseTo(3D, within(1.0E-9D));
    assertThat(away.damage()).isEqualTo(2D);
  }

  @Test
  void anUnreadSkeletonsArrowIsLeftAlone() {
    learn(1);
    FakeLiving skeleton = mob("skeleton", 10.5D);

    FakeProjectile arrow = shoot(skeleton, new Vec3(-3D, 0D, 0D));

    assertThat(arrow.velocity().length()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void aBossGetsHalfTheEffect() {
    SeenItComing ability = learn(3);
    FakeLiving boss = mob("wither", 2.5D);
    boss.trait(EntityTrait.BOSS);
    FakeLiving zombie = zombie(3.5D);

    assertThat(ability.factor(zombie, 3)).isEqualTo(2D);
    assertThat(ability.factor(boss, 3)).isEqualTo(1.5D);
    assertThat(ability.speed(zombie, 3)).isEqualTo(0.5D);
    assertThat(ability.speed(boss, 3)).isEqualTo(0.75D);
  }

  @Test
  void lookingAwayLetsTheSlowLapse() {
    learn(1);
    FakeLiving zombie = zombie(2.5D);
    read(zombie);
    clock.advance(6 * SECOND);

    assertThat(swing(zombie, MOB_ATTACK).isCancelled()).isFalse();
    clock.advance(100L);
    assertThat(swing(zombie, MOB_ATTACK).isCancelled()).isFalse();
  }

  @Test
  void theLingerAndTheCrowdGrowWithTheLevel() {
    SeenItComing ability = learn(1);

    assertThat(ability.lingerMillis(1)).isEqualTo(5 * SECOND);
    assertThat(ability.lingerMillis(3)).isEqualTo(10 * SECOND);
    assertThat(ability.maxMobs(1)).isEqualTo(3);
    assertThat(ability.maxMobs(3)).isEqualTo(6);
    assertThat(ability.factor(zombie(2.5D), 2)).isEqualTo(1.75D);
    assertThat(ability.speed(zombie(2.5D), 2)).isEqualTo(0.6D);
  }

  @Test
  void onlyTheNewestReadsAreSlowedUpToTheLimit() {
    SeenItComing ability = learn(1);
    FakeLiving oldest = zombie(2.5D);
    read(oldest);
    for (int index = 0; index < 3; index++) {
      clock.advance(10L);
      read(zombie(3.5D + index));
    }

    List<LivingRef> slowed = ability.slowed(bench.player, 1);

    assertThat(slowed).hasSize(3);
    assertThat(slowed).doesNotContain(oldest);
  }

  @Test
  void aMobsDeathForgetsItsLastHit() {
    learn(1);
    FakeLiving zombie = zombie(2.5D);
    read(zombie);
    swing(zombie, MOB_ATTACK);

    bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));

    assertThat(swing(zombie, MOB_ATTACK).isCancelled()).isFalse();
  }

  private SeenItComing learn(int level) {
    bench.ability("discovery", "chronos", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "chronos", AbilitySlot.SECOND, SeenItComing.class);
  }

  private FakeLiving zombie(double x) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D);
  }

  private FakeLiving mob(String type, double x) {
    FakeLiving mob = new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    return bench.world.add(mob);
  }

  /** An Insight read of {@code target} that finished just now. */
  private void read(LivingRef target) {
    long now = AdaptApi.clock().millis();
    InsightReads.observe(bench.player, target, now - HOLD, HOLD);
    InsightReads.observe(bench.player, target, now, HOLD);
  }

  private EntityDamageByEntityEvent swing(FakeLiving mob, Id type) {
    return damage(mob, mob, type, 3D);
  }

  private EntityDamageByEntityEvent damage(FakeLiving direct, FakeLiving cause, Id type, double amount) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, direct, cause, DamageCause.ENTITY_ATTACK, type,
        amount, false, FinalDamage.IDENTITY));
  }

  private FakeProjectile shoot(FakeLiving shooter, Vec3 velocity) {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), shooter.location().add(0D, 1.5D, 0D));
    arrow.setShooter(shooter);
    arrow.setVelocity(velocity);
    arrow.setDamage(2D);
    bench.world.add(arrow);
    bench.adapt.post(new ProjectileLaunchEvent(arrow));
    return arrow;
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
