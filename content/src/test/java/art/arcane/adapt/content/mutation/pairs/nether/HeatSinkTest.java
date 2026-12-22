package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Nether leading Blocking, first ability: Heat Sink stores blocked damage as heat and vents it as a cone of fire. */
class HeatSinkTest {
  @TempDir
  Path data;

  private NetherBench nether;
  private FakeLiving attacker;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillBlocking.class, "blocking");
    nether.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    attacker = nether.zombie(0.5D, 2.5D);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void heatEqualsBlockedDamage() {
    HeatSink sink = nether.learn(AbilitySlot.FIRST, 1, HeatSink.class);

    blocked(attacker, 6D);

    assertThat(sink.stored(nether.bench.player)).isEqualTo(6D);
  }

  @Test
  void theCapHoldsAndRisesWithLevel() {
    HeatSink sink = nether.learn(AbilitySlot.FIRST, 1, HeatSink.class);
    blocked(attacker, 8D);
    blocked(attacker, 8D);
    assertThat(sink.stored(nether.bench.player)).isEqualTo(12D);

    nether.learn(AbilitySlot.FIRST, 3, HeatSink.class);
    blocked(attacker, 8D);
    blocked(attacker, 8D);
    assertThat(sink.stored(nether.bench.player)).isEqualTo(24D);
  }

  @Test
  void blockedFireStoresDouble() {
    HeatSink sink = nether.learn(AbilitySlot.FIRST, 1, HeatSink.class);
    attacker.setFireTicks(100);

    blocked(attacker, 3D);

    assertThat(sink.stored(nether.bench.player)).isEqualTo(6D);
  }

  @Test
  void aLoneTargetTakesTheWholeVent() {
    nether.learn(AbilitySlot.FIRST, 1, HeatSink.class);
    blocked(attacker, 10D);

    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isTrue();
    assertThat(attacker.damageTaken()).isCloseTo(10D, within(1.0E-9D));
    assertThat(NetherBurn.state(attacker)).isNotNull();
    assertThat(attacker.velocity().z()).isPositive();
  }

  @Test
  void theVentSplitsButNeverBelowHalfEach() {
    HeatSink sink = nether.learn(AbilitySlot.FIRST, 1, HeatSink.class);
    FakeLiving left = nether.zombie(1.5D, 3.5D);
    FakeLiving right = nether.zombie(-0.5D, 3.5D);
    blocked(attacker, 12D);

    swap();

    assertThat(attacker.damageTaken()).isCloseTo(6D, within(1.0E-9D));
    assertThat(left.damageTaken()).isCloseTo(6D, within(1.0E-9D));
    assertThat(right.damageTaken()).isCloseTo(6D, within(1.0E-9D));
    assertThat(sink.stored(nether.bench.player)).isZero();
    assertThat(sink.share(12D, 2)).isEqualTo(6D);
    assertThat(sink.share(12D, 1)).isEqualTo(12D);
  }

  @Test
  void aCreatureBehindIsNotHit() {
    nether.learn(AbilitySlot.FIRST, 3, HeatSink.class);
    FakeLiving behind = nether.zombie(0.5D, -2.5D);
    blocked(attacker, 10D);

    swap();

    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void swapDoesNotSwapHandsWhileBlockingButDoesOtherwise() {
    nether.learn(AbilitySlot.FIRST, 1, HeatSink.class);

    nether.bench.player.setBlocking(true);
    assertThat(swap().isCancelled()).isTrue();

    nether.bench.player.setBlocking(false);
    PlayerSwapHandItemsEvent lowered = nether.bench.adapt.post(new PlayerSwapHandItemsEvent(nether.bench.player,
        nether.bench.player.inventory().mainHand(), nether.bench.player.inventory().offHand()));
    assertThat(lowered.isCancelled()).isFalse();
  }

  @Test
  void hitsFromOwnPetsStoreNothing() {
    HeatSink sink = nether.learn(AbilitySlot.FIRST, 3, HeatSink.class);
    FakeLiving wolf = nether.mob("wolf", 0.5D, 2.5D);
    wolf.setTameOwner(nether.bench.player.uuid());

    blocked(wolf, 6D);

    assertThat(sink.stored(nether.bench.player)).isZero();
  }

  @Test
  void farmedMobsStoreNothing() {
    HeatSink sink = nether.learn(AbilitySlot.FIRST, 3, HeatSink.class);
    MobOrigin.record(attacker, CreatureSpawnEvent.Reason.SPAWNER);

    blocked(attacker, 6D);

    assertThat(sink.stored(nether.bench.player)).isZero();
  }

  @Test
  void heatHoldsFiveSecondsThenFadesOneASecond() {
    HeatSink sink = nether.learn(AbilitySlot.FIRST, 1, HeatSink.class);
    blocked(attacker, 10D);

    nether.bench.advance(100);
    assertThat(sink.stored(nether.bench.player)).isEqualTo(10D);

    nether.bench.advance(40);
    assertThat(sink.stored(nether.bench.player)).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void theVentCoolsDown() {
    HeatSink sink = nether.learn(AbilitySlot.FIRST, 1, HeatSink.class);
    blocked(attacker, 6D);
    swap();
    blocked(attacker, 6D);

    swap();

    assertThat(sink.stored(nether.bench.player)).isEqualTo(6D);
    assertThat(attacker.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  /** The attacker's melee hit lands on the raised shield, which takes all of it. */
  private EntityDamageByEntityEvent blocked(LivingRef from, double damage) {
    nether.bench.player.setBlocking(true);
    BlockedDamage all = (double base) -> base;
    return BridgedPost.post(nether.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(nether.bench.player, from, from,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY, all));
  }

  private PlayerSwapHandItemsEvent swap() {
    nether.bench.player.setBlocking(true);
    return nether.bench.adapt.post(new PlayerSwapHandItemsEvent(nether.bench.player,
        nether.bench.player.inventory().mainHand(), nether.bench.player.inventory().offHand()));
  }
}
