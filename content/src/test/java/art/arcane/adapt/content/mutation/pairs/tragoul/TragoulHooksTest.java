package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.BloodCost;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;

/** The hooks on TragOul's upgrades and pair support that other pairs call, run on a mutated TragOul line. */
class TragoulHooksTest {
  private static final Id PLAYER_ATTACK = Id.minecraft("player_attack");
  private static final Id BONE = Id.minecraft("bone");

  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillBlocking.class, "blocking");
    hits.learn(AbilitySlot.SECOND, 1);
    hits.bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  @Test
  void healCappedStopsAtTheSecondsSiphonCap() {
    CrimsonTide tide = hits.tide(1);
    hits.bench.player.setHealth(2D);

    double first = tide.healCapped(hits.bench.player, 100D);
    double second = tide.healCapped(hits.bench.player, 100D);

    assertThat(first).isCloseTo(tide.getHealCapPerSecond(1), within(1.0E-9D));
    assertThat(second).isZero();
    assertThat(hits.bench.player.health()).isCloseTo(2D + first, within(1.0E-9D));
  }

  @Test
  void bloodCostSpendsBloodThenHealthAndNeverPassesTheFloor() {
    CrimsonTide tide = hits.tide(1);
    hits.bench.player.setHealth(10D);
    tide.fillUndrained(hits.bench.player, 4D);

    assertThat(BloodCost.pay(hits.bench.player, 6D, 1D, false)).isTrue();

    assertThat(tide.blood(hits.bench.player)).isZero();
    assertThat(hits.bench.player.health()).isCloseTo(8D, within(1.0E-9D));
    assertThat(BloodCost.pay(hits.bench.player, 20D, 1D, false)).isFalse();
    assertThat(hits.bench.player.health()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void bloodCostFromTheReservoirOnlyNeverTouchesHealth() {
    CrimsonTide tide = hits.tide(1);
    hits.bench.player.setHealth(10D);
    tide.fillUndrained(hits.bench.player, 3D);

    assertThat(BloodCost.pay(hits.bench.player, 4D, 1D, true)).isFalse();
    assertThat(tide.blood(hits.bench.player)).isCloseTo(3D, within(1.0E-9D));
    assertThat(BloodCost.pay(hits.bench.player, 2D, 1D, true)).isTrue();

    assertThat(tide.blood(hits.bench.player)).isCloseTo(1D, within(1.0E-9D));
    assertThat(hits.bench.player.health()).isEqualTo(10D);
  }

  @Test
  void bloodCostStopsAtTheFloorWhenHealthMustPay() {
    hits.tide(1);
    hits.bench.player.setHealth(5D);

    assertThat(BloodCost.pay(hits.bench.player, 4D, 2D, false)).isFalse();
    assertThat(BloodCost.pay(hits.bench.player, 3D, 2D, false)).isTrue();

    assertThat(hits.bench.player.health()).isCloseTo(2D, within(1.0E-9D));
  }

  @Test
  void onSaveTellsListenersAfterTheDeathSave() {
    hits.bench.upgrade("tragoul", Deathless.class, 1);
    List<PlayerRef> saved = new ArrayList<>();
    Subscription subscription = Deathless.onSave(saved::add);
    hits.bench.player.setHealth(4D);

    hits.bench.adapt.post(lethal());

    assertThat(saved).containsExactly(hits.bench.player);
    assertThat(hits.bench.player.health()).isEqualTo(1D);
    subscription.cancel();
    hits.bench.player.setHealth(4D);
    hits.bench.advance(20 * 120);
    hits.bench.adapt.post(lethal());
    assertThat(saved).hasSize(1);
  }

  @Test
  void skipAbsorbKeepsDeathlessFromAbsorbingTheHit() {
    Deathless deathless = hits.bench.upgrade("tragoul", Deathless.class, 1);
    hits.bench.player.inventory().addItem(new FakeItem(BONE, 4));
    EntityDamageEvent skipped = hit(10D);
    deathless.skipAbsorb(skipped);

    hits.bench.adapt.post(skipped);

    assertThat(skipped.damage()).isEqualTo(10D);
    assertThat(hits.bench.player.inventory().contains(BONE, 4)).isTrue();
    EntityDamageEvent plain = hits.bench.adapt.post(hit(10D));
    assertThat(plain.damage()).isCloseTo(10D * (1D - deathless.getAbsorbPercent(1)), within(1.0E-9D));
  }

  @Test
  void aHitSkippedAtAnEarlierPriorityIsNotAbsorbed() {
    Deathless deathless = hits.bench.upgrade("tragoul", Deathless.class, 1);
    hits.bench.player.inventory().addItem(new FakeItem(BONE, 4));
    hits.bench.adapt.bus().register(this, EntityDamageEvent.class, EventPriority.LOW, deathless::skipAbsorb);

    EntityDamageEvent hit = BridgedPost.post(hits.bench.adapt.bus(), () -> hit(10D));

    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(hits.bench.player.inventory().contains(BONE, 4)).isTrue();
  }

  @Test
  void onBoneSpentFiresOncePerAbsorbedHit() {
    hits.bench.upgrade("tragoul", Deathless.class, 1);
    hits.bench.player.inventory().addItem(new FakeItem(BONE, 4));
    List<EntityDamageEvent> spent = new ArrayList<>();
    Subscription subscription = TragoulMarrowArmor.onBoneSpent((PlayerRef player, EntityDamageEvent event) -> spent.add(event));

    EntityDamageEvent absorbed = hits.bench.adapt.post(hit(10D));

    assertThat(spent).containsExactly(absorbed);
    subscription.cancel();
  }

  @Test
  void thornsHealGoesThroughTheTidesCapUnlessItPassesIt() {
    CrimsonTide tide = hits.tide(1);
    hits.bench.player.setHealth(1D);

    ThornsHits.heal(hits.bench.player, 100D, false);
    double capped = hits.bench.player.health();
    ThornsHits.heal(hits.bench.player, 4D, true);

    assertThat(capped).isCloseTo(1D + tide.getHealCapPerSecond(1), within(1.0E-9D));
    assertThat(hits.bench.player.health()).isCloseTo(capped + 4D, within(1.0E-9D));
  }

  @Test
  void aServantRisesForTheOwnerAndTakesItsTarget() {
    FakeWorld world = spy(hits.bench.world);
    doAnswer((org.mockito.invocation.InvocationOnMock invocation) -> {
      Loc at = invocation.getArgument(1);
      ServantTestRaise.ServantTestMob servant = new ServantTestRaise.ServantTestMob(Id.minecraft("skeleton"), at);
      invocation.<Consumer<EntityRef>>getArgument(2).accept(servant);
      return hits.bench.world.add(servant);
    }).when(world).spawn(eq(Id.minecraft("skeleton")), any(Loc.class), any());
    LivingRef target = hits.zombie(5.5D);

    MobRef servant = ServantRaises.raise(hits.bench.player, new Loc(world, 0.5D, 61D, 0.5D), 200, target);

    assertThat(servant).isNotNull();
    assertThat(((ServantTestRaise.ServantTestMob) servant).target()).isSameAs(target);
    assertThat(ServantRaises.raise(hits.bench.player, new Loc(world, 0.5D, 61D, 0.5D), 0, null)).isNull();
  }

  @Test
  void anUnpaidSpotBurstHurtsButCountsNothing() {
    PlagueNova plague = hits.bench.upgrade("tragoul", PlagueNova.class, 1);
    FakeLiving first = hits.zombie(5.5D);
    FakeLiving second = hits.zombie(6.5D);
    double detonated = hits.bench.profile.getData().getStat("tragoul.plague-nova.mobs-detonated");

    plague.burstAt(hits.bench.player, hits.bench.player.location(), 8D, 4D, false, false);
    hits.bench.advance(15);

    assertThat(first.damageTaken()).isCloseTo(4D, within(1.0E-9D));
    assertThat(second.damageTaken()).isCloseTo(4D, within(1.0E-9D));
    assertThat(hits.bench.profile.getData().getStat("tragoul.plague-nova.mobs-detonated")).isEqualTo(detonated);
  }

  @Test
  void aPaidSpotBurstCountsItsHits() {
    PlagueNova plague = hits.bench.upgrade("tragoul", PlagueNova.class, 1);
    hits.zombie(5.5D);
    double detonated = hits.bench.profile.getData().getStat("tragoul.plague-nova.mobs-detonated");

    plague.burstAt(hits.bench.player, hits.bench.player.location(), 8D, 4D, false);
    hits.bench.advance(15);

    assertThat(hits.bench.profile.getData().getStat("tragoul.plague-nova.mobs-detonated")).isGreaterThan(detonated);
  }

  private EntityDamageEvent hit(double damage) {
    return new EntityDamageEvent(hits.bench.player, DamageCause.ENTITY_ATTACK, PLAYER_ATTACK, damage, FinalDamage.IDENTITY);
  }

  private EntityDamageEvent lethal() {
    return hit(50D);
  }
}
