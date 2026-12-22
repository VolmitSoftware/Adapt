package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterStrengthBuff;
import art.arcane.adapt.content.adaptation.hunter.HunterStruck;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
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

/** Discovery leading Hunter, first ability: Sighted marks a quarry whose hits fire free, mob-facing Struck boons. */
class SightedTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillHunter.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 4.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aLookMarksTheQuarryAndAHitOnItFiresBoonsWithNoHunger() {
    Sighted sighted = mark(1);

    assertThat(sighted.quarry(bench.player)).isNotNull();
    assertThat(sighted.quarry(bench.player).uuid()).isEqualTo(zombie.uuid());
    bench.kit.hit(bench.player, zombie, 5D, false);

    assertThat(bench.player.hasEffect(Sighted.SPEED)).isTrue();
    assertThat(bench.player.hasEffect(HunterStruck.REGENERATION)).isTrue();
    assertThat(bench.player.hasEffect(HunterStruck.HUNGER)).isFalse();
  }

  @Test
  void hungerAlreadyOnThePlayerDoesNotStopQuarryBoons() {
    mark(1);
    bench.player.addEffect(EffectInstance.of(HunterStruck.HUNGER, 200, 0));

    bench.kit.hit(bench.player, zombie, 5D, false);

    assertThat(bench.player.hasEffect(Sighted.SPEED)).isTrue();
  }

  @Test
  void aStarvingPlayerGetsNoPoisonFromQuarryBoons() {
    mark(1);
    bench.player.setFoodLevel(0);

    bench.kit.hit(bench.player, zombie, 5D, false);

    assertThat(bench.player.hasEffect(Sighted.SPEED)).isTrue();
    assertThat(bench.player.hasEffect(HunterStruck.POISON)).isFalse();
  }

  @Test
  void theAttackBonusLandsOnMobsAndNeverOnPlayers() {
    mark(1);
    double bonus = HunterStrengthBuff.strengthDamageBonus(1);
    bench.kit.hit(bench.player, zombie, 5D, false);

    FakeLiving skeleton = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    assertThat(bench.kit.hit(bench.player, skeleton, 5D, false).damage()).isCloseTo(5D + bonus, within(1.0E-9D));
    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isCloseTo(5D + bonus, within(1.0E-9D));
    FakePlayer other = bench.platform.player("Other", 2D, SignatureBench.Y, 0D);
    assertThat(pvp(bench.player, other).damage()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void hittingAPlayerEndsQuarrySpeedAndRegeneration() {
    mark(1);
    bench.kit.hit(bench.player, zombie, 5D, false);
    assertThat(bench.player.hasEffect(Sighted.SPEED)).isTrue();

    pvp(bench.player, bench.platform.player("Other", 2D, SignatureBench.Y, 0D));

    assertThat(bench.player.hasEffect(Sighted.SPEED)).isFalse();
    assertThat(bench.player.hasEffect(HunterStruck.REGENERATION)).isFalse();
  }

  @Test
  void beingHitByAMobStillPaysTheNormalHungerCost() {
    mark(1);
    bench.player.setHealth(bench.player.maxHealth() * 0.2D);

    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
    bench.advance(2);

    assertThat(bench.player.hasEffect(HunterStruck.HUNGER)).isTrue();
  }

  @Test
  void anUnmarkedMobFiresNothing() {
    bench.ability("discovery", "hunter", AbilitySlot.FIRST, 1);
    bench.upgrade("hunter", BloodFrenzy.class, 1);
    FakeLiving behind = MutationKit.zombie(bench.world, -6.5D, SignatureBench.Y, -6.5D);

    bench.kit.hit(bench.player, behind, 5D, false);

    assertThat(bench.player.hasEffect(Sighted.SPEED)).isFalse();
  }

  @Test
  void thePaceShortensWithLevel() {
    Sighted sighted = mark(1);
    assertThat(sighted.paceMillis(1)).isEqualTo(1500L);
    assertThat(sighted.paceMillis(3)).isEqualTo(1000L);
    assertThat(sighted.glowRange(1)).isEqualTo(48D);
    assertThat(sighted.glowRange(3)).isEqualTo(96D);

    assertThat(firesAfter(0L)).isTrue();
    assertThat(firesAfter(1_200L)).isFalse();
    assertThat(firesAfter(400L)).isTrue();
  }

  @Test
  void aBossQuarryFiresAtHalfPace() {
    zombie.trait(EntityTrait.BOSS);
    mark(3);

    assertThat(firesAfter(0L)).isTrue();
    assertThat(firesAfter(1_500L)).isFalse();
    assertThat(firesAfter(600L)).isTrue();
  }

  private boolean firesAfter(long millis) {
    clock.advance(millis);
    bench.player.removeEffect(Sighted.SPEED);
    bench.kit.hit(bench.player, zombie, 5D, false);
    return bench.player.hasEffect(Sighted.SPEED);
  }

  private EntityDamageByEntityEvent pvp(FakePlayer attacker, FakePlayer victim) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 5D, false, FinalDamage.IDENTITY));
  }

  private Sighted mark(int level) {
    bench.ability("discovery", "hunter", AbilitySlot.FIRST, level);
    Sighted sighted = bench.handler("discovery", "hunter", AbilitySlot.FIRST, Sighted.class);
    sighted.getConfig().markMillis = 0L;
    sighted.onTick();
    bench.advance(2);
    bench.upgrade("hunter", BloodFrenzy.class, 1);
    return sighted;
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
