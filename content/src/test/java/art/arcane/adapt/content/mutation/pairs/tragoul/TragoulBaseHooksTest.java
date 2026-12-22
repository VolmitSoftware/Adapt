package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCorpseExplosion;
import art.arcane.adapt.content.adaptation.tragoul.TragoulHealing;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLance;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLances;
import art.arcane.adapt.content.adaptation.tragoul.TragoulThorns;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The hooks on TragOul's own adaptations that pairs call, run on an unmutated TragOul line. */
class TragoulBaseHooksTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class));
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void detonateBurstsTheNovaAtTheCorpseForTheMultiple() {
    TragoulCorpseExplosion explosion = learn(TragoulCorpseExplosion.ID, TragoulCorpseExplosion.class, 1);
    FakeLiving corpse = zombie(3.5D);
    FakeLiving bystander = zombie(5.5D);

    explosion.detonate(bench.player, corpse, 2D, 6D);
    bench.advance(15);

    assertThat(bystander.damageTaken()).isCloseTo(explosion.getNovaDamage(1, 20D) * 2D, within(1.0E-9D));
  }

  @Test
  void detonateDoesNothingWithoutTheAdaptation() {
    TragoulCorpseExplosion explosion = PairAbility.owned(TragoulCorpseExplosion.ID, TragoulCorpseExplosion.class);
    FakeLiving corpse = zombie(3.5D);
    FakeLiving bystander = zombie(5.5D);

    explosion.detonate(bench.player, corpse, 2D, 6D);
    bench.advance(15);

    assertThat(bystander.damageTaken()).isZero();
  }

  @Test
  void scaleStampsTheDyingMobsOwnNova() {
    TragoulCorpseExplosion explosion = learn(TragoulCorpseExplosion.ID, TragoulCorpseExplosion.class, 1);
    FakeLiving corpse = killedZombie(3.5D);
    FakeLiving bystander = zombie(5.5D);
    NovaBursts.scale(corpse, 2D, 0D);
    NovaBursts.scale(corpse, 1.5D, 0D);

    die(corpse);
    bench.advance(15);

    assertThat(bystander.damageTaken()).isCloseTo(explosion.getNovaDamage(1, 20D) * 3D, within(1.0E-9D));
  }

  @Test
  void aHeldNovaBurstsOnceWhereItIsReleased() {
    TragoulCorpseExplosion explosion = learn(TragoulCorpseExplosion.ID, TragoulCorpseExplosion.class, 1);
    FakeLiving corpse = killedZombie(3.5D);
    FakeLiving nearCorpse = zombie(5.5D);
    FakeLiving elsewhere = zombie(40.5D);
    Loc there = new Loc(bench.world, 40.5D, SignatureBench.Y, 0.5D);

    assertThat(NovaBursts.hold(bench.player, corpse)).isTrue();
    die(corpse);
    bench.advance(15);
    assertThat(nearCorpse.damageTaken()).isZero();

    NovaBursts.release(bench.player, there, 1D, 0D);
    bench.advance(15);
    NovaBursts.release(bench.player, there, 1D, 0D);
    bench.advance(15);

    assertThat(elsewhere.damageTaken()).isCloseTo(explosion.getNovaDamage(1, 20D), within(1.0E-9D));
  }

  @Test
  void aCorpseThatWouldNotBurstIsNotHeld() {
    FakeLiving corpse = killedZombie(3.5D);

    assertThat(NovaBursts.hold(bench.player, corpse)).isFalse();
  }

  @Test
  void thornsReflectSendsTheLevelsThornsBackOncePerAttacker() {
    TragoulThorns thorns = learn(TragoulThorns.ID, TragoulThorns.class, 2);
    FakeLiving attacker = zombie(5.5D);
    FakeLiving small = zombie(6.5D);

    double reflected = thorns.reflect(bench.player, attacker, 100D);
    double again = thorns.reflect(bench.player, attacker, 100D);
    double capped = thorns.reflect(bench.player, small, 0.5D);
    bench.advance(4);

    assertThat(reflected).isPositive();
    assertThat(again).isZero();
    assertThat(capped).isEqualTo(0.5D);
    assertThat(attacker.damageTaken()).isCloseTo(reflected, within(1.0E-9D));
    assertThat(small.damageTaken()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void thornsReflectNeedsTheAdaptation() {
    TragoulThorns thorns = PairAbility.owned(TragoulThorns.ID, TragoulThorns.class);

    assertThat(thorns.reflect(bench.player, zombie(5.5D), 10D)).isZero();
  }

  @Test
  void willOfPainAmountFollowsTheOwnersLevel() {
    TragoulHealing healing = PairAbility.owned(TragoulHealing.ID, TragoulHealing.class);
    assertThat(healing.amount(bench.player)).isZero();

    learn(TragoulHealing.ID, TragoulHealing.class, 3);

    assertThat(healing.amount(bench.player)).isCloseTo(healing.getDrainDamage(3), within(1.0E-9D));
  }

  @Test
  void aFiredLanceHurtsTheChosenTargetForTheSetDamage() {
    TragoulLance lance = learn(TragoulLance.ID, TragoulLance.class, 1);
    List<Boolean> landed = new ArrayList<>();
    TragoulLances lances = lances(lance, landed);
    FakeLiving target = zombie(6.5D);

    boolean sent = lances.fire(bench.player, bench.player.location(), target, 5D, false);
    bench.advance(30);

    assertThat(sent).isTrue();
    assertThat(target.damageTaken()).isCloseTo(5D, within(1.0E-9D));
    assertThat(landed).hasSize(1);
  }

  @Test
  void aFiredLanceNeedsTheAdaptationAndALivingTarget() {
    TragoulLance lance = PairAbility.owned(TragoulLance.ID, TragoulLance.class);
    TragoulLances lances = lances(lance, new ArrayList<>());
    FakeLiving target = zombie(6.5D);

    assertThat(lances.fire(bench.player, bench.player.location(), target, 5D, false)).isFalse();
    learn(TragoulLance.ID, TragoulLance.class, 1);
    assertThat(lances.fire(bench.player, bench.player.location(), target, 0D, false)).isFalse();
    assertThat(lances.fire(bench.player, bench.player.location(), bench.player, 5D, false)).isFalse();
  }

  @Test
  void aKillingLanceFollowsTheNextMobOnlyWhenChained() {
    TragoulLance lance = learn(TragoulLance.ID, TragoulLance.class, 3);
    TragoulLances lances = lances(lance, new ArrayList<>());
    FakeLiving first = zombie(6.5D);
    first.setHealth(2D);
    FakeLiving next = zombie(8.5D);

    lances.fire(bench.player, bench.player.location(), first, 5D, true);
    bench.advance(40);

    assertThat(first.isDead()).isTrue();
    assertThat(next.damageTaken()).isPositive();
  }

  @Test
  void aSingleLanceDoesNotChain() {
    TragoulLance lance = learn(TragoulLance.ID, TragoulLance.class, 3);
    TragoulLances lances = lances(lance, new ArrayList<>());
    FakeLiving first = zombie(6.5D);
    first.setHealth(2D);
    FakeLiving next = zombie(8.5D);

    lances.fire(bench.player, bench.player.location(), first, 5D, false);
    bench.advance(40);

    assertThat(first.isDead()).isTrue();
    assertThat(next.damageTaken()).isZero();
  }

  private TragoulLances lances(Adaptation<?> owner, List<Boolean> landed) {
    Cooldowns cooldowns = mock(Cooldowns.class);
    when(cooldowns.isReady(any(), anyLong())).thenReturn(true);
    return new TragoulLances(owner, new TragoulLances.Settings() {
      @Override
      public boolean ignorePassiveMobs() {
        return false;
      }

      @Override
      public int seekerDelay() {
        return 2;
      }

      @Override
      public double seekerDamageMultiplier() {
        return 1D;
      }

      @Override
      public double unarmoredDamageMultiplier() {
        return 1D;
      }

      @Override
      public double maxDamage() {
        return 24D;
      }

      @Override
      public double selfDamage(int level) {
        return 0D;
      }
    }, cooldowns, (PlayerRef player, boolean killed) -> landed.add(killed), (PlayerRef player, double damage) -> {
    });
  }

  private <A extends Adaptation<?>> A learn(Id id, Class<A> type, int level) {
    A adaptation = PairAbility.owned(id, type);
    bench.profile.getData().getSkillLine("tragoul").setAdaptation(adaptation, level);
    return adaptation;
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(20D);
    return zombie;
  }

  private FakeLiving killedZombie(double x) {
    FakeLiving corpse = new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, x, SignatureBench.Y, 0.5D)) {
      @Override
      public PlayerRef killer() {
        return bench.player;
      }
    };
    corpse.trait(art.arcane.adapt.platform.entity.EntityTrait.MONSTER);
    corpse.trait(art.arcane.adapt.platform.entity.EntityTrait.ENEMY);
    corpse.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    return bench.world.add(corpse);
  }

  private void die(LivingRef corpse) {
    corpse.setHealth(0D);
    bench.adapt.post(new EntityDeathEvent(corpse, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
  }
}
