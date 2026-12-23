package art.arcane.adapt.content.adaptation.tragoul.upgraded;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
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
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;

/** The hooks on Crimson Tide that pairs call: siphon, heal, reservoir holds and the thorns and drain scales. */
class CrimsonTideHooksTest {
  private static final Id PLAYER_ATTACK = Id.minecraft("player_attack");
  private static final Id TEST = Id.adapt("test/crimson_tide_hooks");

  @TempDir
  Path data;

  private SignatureBench bench;
  private CrimsonTide tide;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillBlocking.class));
    bench.ability("tragoul", "blocking", AbilitySlot.SECOND, 1);
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    tide = bench.upgrade("tragoul", CrimsonTide.class, 1);
  }

  @AfterEach
  void stop() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    bench.close();
  }

  @Test
  void siphonHealsInsideTheCapAndBanksTheRest() {
    bench.player.setHealth(18D);

    double healed = tide.siphon(bench.player, 10D, false);

    assertThat(healed).isCloseTo(2D, within(1.0E-9D));
    assertThat(bench.player.health()).isCloseTo(20D, within(1.0E-9D));
    assertThat(tide.blood(bench.player)).isCloseTo(tide.getHealCapPerSecond(1) - 2D, within(1.0E-9D));
  }

  @Test
  void aFarmedSiphonPaysNothing() {
    bench.player.setHealth(10D);

    assertThat(tide.siphon(bench.player, 10D, true)).isZero();
    assertThat(bench.player.health()).isEqualTo(10D);
    assertThat(tide.blood(bench.player)).isZero();
  }

  @Test
  void healStaysInsideTheCapAndNeverFillsTheReservoir() {
    bench.player.setHealth(18D);

    assertThat(tide.heal(bench.player, 10D)).isCloseTo(2D, within(1.0E-9D));
    assertThat(tide.blood(bench.player)).isZero();
  }

  @Test
  void healingIsTrueOnlyWhileTheTideSetsHealth() {
    FakePlayer watched = spy(bench.player);
    List<Boolean> seen = new ArrayList<>();
    doAnswer((org.mockito.invocation.InvocationOnMock invocation) -> {
      seen.add(CrimsonTide.healing());
      return invocation.callRealMethod();
    }).when(watched).setHealth(anyDouble());
    watched.setHealth(10D);
    seen.clear();

    tide.heal(watched, 2D);

    assertThat(seen).containsExactly(true);
    assertThat(CrimsonTide.healing()).isFalse();
  }

  @Test
  void aSkippedHitIsNotSiphoned() {
    bench.player.setHealth(10D);
    FakeLiving zombie = zombie(2.5D);
    EntityDamageByEntityEvent skipped = strike(zombie, 4D);
    CrimsonTide.skipSiphon(skipped);

    bench.adapt.post(skipped);
    bench.advance(2);
    assertThat(bench.player.health()).isEqualTo(10D);

    double hit = bench.adapt.post(strike(zombie, 4D)).finalDamage();
    bench.advance(2);
    assertThat(bench.player.health()).isCloseTo(10D + (hit * tide.getHealPercent(1)), within(1.0E-9D));
  }

  @Test
  void aHitSkippedAtAnEarlierPriorityIsNotSiphoned() {
    bench.player.setHealth(10D);
    FakeLiving zombie = zombie(2.5D);
    bench.adapt.bus().register(this, EntityDamageByEntityEvent.class, EventPriority.HIGH, CrimsonTide::skipSiphon);

    BridgedPost.post(bench.adapt.bus(), () -> strike(zombie, 4D));
    bench.advance(2);

    assertThat(bench.player.health()).isEqualTo(10D);
  }

  @Test
  void abilityDamageIsNeverSiphoned() {
    bench.player.setHealth(10D);
    AbilityHitLiving zombie = bench.world.add(new AbilityHitLiving(bench.adapt, tide, Id.minecraft("zombie"),
        new Loc(bench.world, 0.5D, SignatureBench.Y, 2.5D)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);

    AbilityDamage.deal(zombie, 4D, bench.player);
    bench.advance(2);

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(bench.player.health()).isEqualTo(10D);
  }

  @Test
  void aSiphonMultiplierScalesAHitUpToTwiceAndSkipsFarmedMobs() {
    bench.player.setHealth(2D);
    subscriptions.add(CrimsonTide.siphonMultiplier(TEST, (PlayerRef player, LivingRef victim) -> 3D));
    FakeLiving natural = zombie(2.5D);
    FakeLiving farmed = zombie(3.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    double naturalHit = bench.adapt.post(strike(natural, 4D)).finalDamage();
    bench.advance(2);
    double scaled = bench.player.health() - 2D;
    double farmedHit = bench.adapt.post(strike(farmed, 4D)).finalDamage();
    bench.advance(2);

    assertThat(scaled).isCloseTo(naturalHit * tide.getHealPercent(1) * 2D, within(1.0E-9D));
    assertThat(bench.player.health() - 2D - scaled).isCloseTo(farmedHit * tide.getHealPercent(1), within(1.0E-9D));
  }

  @Test
  void aHealScaleMultipliesTheShare() {
    bench.player.setHealth(2D);
    subscriptions.add(CrimsonTide.healScale((PlayerRef player) -> 1.5D, (PlayerRef player) -> 1D));

    double hit = bench.adapt.post(strike(zombie(2.5D), 4D)).finalDamage();
    bench.advance(2);

    assertThat(bench.player.health()).isCloseTo(2D + (hit * tide.getHealPercent(1) * 1.5D), within(1.0E-9D));
  }

  @Test
  void overflowListenersGetHealingNeitherHealthNorTheReservoirHeld() {
    bench.player.setHealth(20D);
    tide.fillUndrained(bench.player, tide.getReservoirHealth(1));
    List<Double> lost = new ArrayList<>();
    subscriptions.add(CrimsonTide.onOverflow(TEST, (PlayerRef player, double amount) -> lost.add(amount)));

    assertThat(tide.siphon(bench.player, 4D, false)).isZero();

    assertThat(lost).hasSize(1);
    assertThat(lost.get(0)).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aHoldKeepsTheReservoirFromDrainingOutOfCombat() throws InterruptedException {
    tide.getConfig().combatWindowMillis = 0L;
    tide.getConfig().bloodDrainIntervalMillis = 1L;
    tide.getConfig().bloodDrainPerInterval = 1000D;
    Subscription hold = CrimsonTide.holdDrain((PlayerRef player) -> player.uuid().equals(bench.player.uuid()));
    subscriptions.add(hold);
    tide.fill(bench.player, 4D);

    Thread.sleep(5L);
    assertThat(tide.blood(bench.player)).isCloseTo(4D, within(1.0E-9D));

    hold.cancel();
    Thread.sleep(5L);
    assertThat(tide.blood(bench.player)).isZero();
  }

  @Test
  void thornsForStrikesTheAttackerAtTheScaledThornsAndTellsListeners() {
    tide.getConfig().drainDamageBase = 0D;
    tide.getConfig().drainDamagePerLevel = 0D;
    subscriptions.add(CrimsonTide.thornsScale((PlayerRef player) -> 2D));
    List<LivingRef> struck = new ArrayList<>();
    subscriptions.add(CrimsonTide.onThorns(TEST, (PlayerRef player, LivingRef attacker) -> struck.add(attacker)));
    FakeLiving attacker = zombie(2.5D);

    tide.thornsFor(bench.player, attacker);
    bench.advance(10);

    assertThat(attacker.damageTaken()).isCloseTo(tide.getReflectDamage(1) * 2D, within(1.0E-9D));
    assertThat(struck).containsExactly(attacker);
  }

  @Test
  void aDrainMultiplierScalesTheDrainOnANaturalAttacker() {
    tide.getConfig().reflectDamageBase = 0D;
    tide.getConfig().reflectDamagePerLevel = 0D;
    subscriptions.add(CrimsonTide.drainMultiplier(TEST, (PlayerRef player, LivingRef attacker) -> 3D));
    FakeLiving natural = zombie(2.5D);

    tide.thornsFor(bench.player, natural);
    bench.advance(40);

    assertThat(natural.damageTaken()).isCloseTo(tide.getDrainDamage(1) * 3D, within(1.0E-9D));
  }

  private FakeLiving zombie(double z) {
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, z);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(20D);
    return zombie;
  }

  private EntityDamageByEntityEvent strike(FakeLiving victim, double damage) {
    return new EntityDamageByEntityEvent(victim, bench.player, bench.player, DamageCause.ENTITY_ATTACK, PLAYER_ATTACK,
        damage, false, FinalDamage.IDENTITY);
  }
}
