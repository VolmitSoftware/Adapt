package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.TemperedAegis;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Nether leading Blocking, third ability: Scorched Rim sears and weakens what hits the raised shield in melee. */
class ScorchedRimTest {
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final int WORN = 100;
  private static final int WEAR = 40;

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
  void aBlockedMeleeHitSearsAndWeakensTheAttacker() {
    nether.learn(AbilitySlot.THIRD, 1, ScorchedRim.class);

    melee(attacker, 5D, true);

    NetherBurn.Sear sear = NetherBurn.state(attacker);
    assertThat(sear).isNotNull();
    assertThat(sear.dps()).isEqualTo(1D);
    assertThat(sear.source()).isEqualTo(nether.bench.player.uuid());
    assertThat(attacker.effect(WEAKNESS)).isNotNull();
    assertThat(attacker.effect(WEAKNESS).durationTicks()).isEqualTo(40);
  }

  @Test
  void theTopLevelSearsHarderAndWeakensLonger() {
    nether.learn(AbilitySlot.THIRD, 3, ScorchedRim.class);

    melee(attacker, 5D, true);

    assertThat(NetherBurn.state(attacker).dps()).isEqualTo(2D);
    assertThat(attacker.effect(WEAKNESS).durationTicks()).isEqualTo(80);
  }

  @Test
  void anUnblockedHitDoesNothing() {
    nether.learn(AbilitySlot.THIRD, 3, ScorchedRim.class);

    melee(attacker, 5D, false);

    assertThat(NetherBurn.state(attacker)).isNull();
    assertThat(attacker.hasEffect(WEAKNESS)).isFalse();
  }

  @Test
  void aBlockedArrowIsNotMelee() {
    nether.learn(AbilitySlot.THIRD, 3, ScorchedRim.class);
    FakeLiving skeleton = nether.mob("skeleton", 0.5D, 6.5D);
    FakeProjectile arrow = nether.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1D, 2D)));
    arrow.setShooter(skeleton);
    arrow.setVelocity(new Vec3(0D, 0D, -2D));

    hit(arrow, DamageCause.PROJECTILE, 5D, true);

    assertThat(NetherBurn.state(skeleton)).isNull();
  }

  @Test
  void theSameAttackerIsSearedOncePerGap() {
    nether.learn(AbilitySlot.THIRD, 1, ScorchedRim.class);
    melee(attacker, 5D, true);
    nether.bench.advance(20);
    attacker.removeEffect(WEAKNESS);

    melee(attacker, 5D, true);
    assertThat(attacker.hasEffect(WEAKNESS)).isFalse();

    nether.bench.advance(12);
    melee(attacker, 5D, true);
    assertThat(attacker.hasEffect(WEAKNESS)).isTrue();
  }

  @Test
  void temperedAegisRepairsDoubleFromASearedNaturalAttacker() {
    nether.mutateOnly();
    nether.bench.upgrade("blocking", TemperedAegis.class, 1);
    int plain = repairedBy(attacker);

    nether.learn(AbilitySlot.THIRD, 1, ScorchedRim.class);
    FakeLiving second = nether.zombie(1.5D, 2.5D);
    int scorched = repairedBy(second);

    assertThat(plain).isPositive();
    assertThat(scorched).isEqualTo(2 * plain);
  }

  @Test
  void aFarmedAttackerIsNotRepairedFrom() {
    nether.learn(AbilitySlot.THIRD, 1, ScorchedRim.class);
    nether.bench.upgrade("blocking", TemperedAegis.class, 1);
    MobOrigin.record(attacker, CreatureSpawnEvent.Reason.SPAWNER);

    assertThat(repairedBy(attacker)).isZero();
  }

  /** Durability Tempered Aegis gives back for one blocked melee hit from {@code from}. */
  private int repairedBy(FakeLiving from) {
    ItemRef shield = nether.bench.player.inventory().offHand();
    shield.setDamage(WORN);
    nether.bench.player.inventory().setOffHand(shield);
    melee(from, 6D, true);
    nether.bench.adapt.post(new PlayerItemDamageEvent(nether.bench.player, nether.bench.player.inventory().offHand(), WEAR,
        WEAR));
    nether.bench.advance(2);
    return WORN - nether.bench.player.inventory().offHand().damage();
  }

  private EntityDamageByEntityEvent melee(FakeLiving from, double damage, boolean blocked) {
    return hit(from, DamageCause.ENTITY_ATTACK, damage, blocked);
  }

  private EntityDamageByEntityEvent hit(EntityRef damager, DamageCause cause, double damage, boolean blocked) {
    nether.bench.player.setBlocking(blocked);
    EntityRef source = damager instanceof FakeProjectile shot && shot.shooter() != null ? shot.shooter() : damager;
    if (!blocked) {
      return nether.bench.adapt.post(new EntityDamageByEntityEvent(nether.bench.player, damager, source, cause,
          Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
    }
    BlockedDamage all = (double base) -> base;
    return BridgedPost.post(nether.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(nether.bench.player, damager, source,
        cause, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY, all));
  }
}
