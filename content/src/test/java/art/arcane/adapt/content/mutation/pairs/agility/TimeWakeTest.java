package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Chronos, first ability: Time Wake lays a Frozen Moment field along each air dash. */
class TimeWakeTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theWakeFollowsTheDashPath() {
    learn(1);

    dashAlongX(0.5D, 0.5D);

    AgilityMob onPath = AgilityMob.at(bench, "zombie", 6.5D, 0.5D);
    AgilityMob beside = AgilityMob.at(bench, "zombie", 6.5D, 4.5D);
    AgilityMob behind = AgilityMob.at(bench, "zombie", -6.5D, 0.5D);
    assertThat(moment().insideOwnField(bench.player, onPath)).isTrue();
    assertThat(moment().insideOwnField(bench.player, beside)).isFalse();
    assertThat(moment().insideOwnField(bench.player, behind)).isFalse();
    assertThat(bench.ready(handler())).isFalse();
  }

  @Test
  void mobsInTheWakeAreSlowedAndPlayersAreNot() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 5.5D, 0.5D);
    zombie.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.25D);
    FakePlayer rival = bench.platform.player("Rival", 4.5D, SignatureBench.Y, 0.5D);
    bench.adapt.join(rival);

    dashAlongX(0.5D, 0.5D);
    pulse(4);

    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isLessThan(0.25D);
    assertThat(rival.effect(SLOWNESS)).isNull();
  }

  @Test
  void aShotCrossingTheWakeHangsInTheAir() {
    learn(1);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 6.5D, 12.5D);

    dashAlongX(0.5D, 0.5D);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 5.5D, SignatureBench.Y + 1D, 0.5D)));
    arrow.setShooter(skeleton);
    arrow.setVelocity(new Vec3(0D, 0D, -1D));
    long until = System.currentTimeMillis() + 2_000L;
    while (arrow.hasGravity() && System.currentTimeMillis() < until) {
      pulse(1);
      sleep();
    }

    assertThat(arrow.hasGravity()).isFalse();
  }

  @Test
  void aShotFliesIntoTheWakeBetweenTwoLookupsForMobsAndStillHangs() {
    learn(1);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 6.5D, 12.5D);
    dashAlongX(0.5D, 0.5D);
    pulse(1);

    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 5.5D, SignatureBench.Y + 1D, 0.5D)));
    arrow.setShooter(skeleton);
    arrow.setVelocity(new Vec3(0D, 0D, -1D));
    pulse(2);

    assertThat(arrow.hasGravity()).isFalse();
  }

  @Test
  void aMeleeHitInTheWakeRootsOnceEveryThreeSeconds() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 4.5D, 0.5D);
    dashAlongX(0.5D, 0.5D);

    melee(zombie);
    assertThat(zombie.effect(SLOWNESS)).isNotNull();
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(6);

    zombie.removeEffect(SLOWNESS);
    melee(zombie);
    assertThat(zombie.effect(SLOWNESS)).isNull();
  }

  @Test
  void theDamageBonusNeverStacksWithFrozenMoment() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 4.5D, 0.5D);
    dashAlongX(0.5D, 0.5D);
    pulse(3);
    double wakeOnly = hit(zombie);

    castFrozenMoment(4.5D, SignatureBench.Y, 0.5D);
    pulse(3);
    double both = hit(zombie);

    assertThat(wakeOnly).isGreaterThan(8D);
    assertThat(both).isEqualTo(wakeOnly);
  }

  @Test
  void aHigherLevelLaysAWiderWake() {
    learn(1);
    noCooldown();
    dashAlongX(0.5D, 0.5D);
    AgilityMob near = AgilityMob.at(bench, "zombie", 6.5D, 1.8D);
    assertThat(moment().insideOwnField(bench.player, near)).isFalse();

    bench.kit.learn("agility", "chronos", AbilitySlot.FIRST, 3);
    dashAlongX(0.5D, 20.5D);
    AgilityMob wide = AgilityMob.at(bench, "zombie", 6.5D, 21.8D);

    assertThat(moment().insideOwnField(bench.player, wide)).isTrue();
  }

  @Test
  void aDashOnCooldownLaysNoWake() {
    learn(1);
    dashAlongX(0.5D, 0.5D);

    dashAlongX(0.5D, 10.5D);

    AgilityMob second = AgilityMob.at(bench, "zombie", 6.5D, 10.5D);
    assertThat(moment().insideOwnField(bench.player, second)).isFalse();
  }

  @Test
  void atMostTwoWakesStandAndTheOldestCloses() {
    learn(1);
    noCooldown();

    dashAlongX(0.5D, 0.5D);
    dashAlongX(0.5D, 10.5D);
    dashAlongX(0.5D, 20.5D);

    assertThat(moment().insideOwnField(bench.player, AgilityMob.at(bench, "zombie", 6.5D, 0.5D))).isFalse();
    assertThat(moment().insideOwnField(bench.player, AgilityMob.at(bench, "zombie", 6.5D, 10.5D))).isTrue();
    assertThat(moment().insideOwnField(bench.player, AgilityMob.at(bench, "zombie", 6.5D, 20.5D))).isTrue();
  }

  /** Air dashes from {@code x, z} and carries the player one block a tick along +x until the wake is laid. */
  private void dashAlongX(double x, double z) {
    bench.player.teleport(new Loc(bench.world, x, SignatureBench.Y, z), TeleportCause.PLUGIN);
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    bench.advance(1);
    for (int tick = 1; tick <= 12; tick++) {
      bench.player.setOnGround(false);
      bench.player.moveTo(new Loc(bench.world, x + tick, SignatureBench.Y, z));
      bench.advance(1);
    }
    bench.player.setOnGround(true);
  }

  /** Throws a Frozen Moment shard that opens its field at {@code x, y, z}. */
  private void castFrozenMoment(double x, double y, double z) {
    bench.upgrade("chronos", FrozenMoment.class, 1);
    bench.player.setSneaking(true);
    bench.player.holding(new FakeItem(Id.minecraft("amethyst_shard"), 4));
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    FakeProjectile shard = bench.player.launched().getLast();
    shard.teleport(new Loc(bench.world, x, y, z), TeleportCause.PLUGIN);
    bench.world.set((int) Math.floor(x), (int) Math.floor(y) - 1, (int) Math.floor(z), "stone");
    bench.adapt.post(new ProjectileHitEvent(shard, null,
        bench.world.blockAt((int) Math.floor(x), (int) Math.floor(y) - 1, (int) Math.floor(z)), BlockFace.UP));
    bench.player.setSneaking(false);
  }

  private void pulse(int ticks) {
    for (int tick = 0; tick < ticks; tick++) {
      moment().onTick();
      bench.advance(1);
    }
  }

  /** Field pulses run on wall time, a quarter second apart. */
  private static void sleep() {
    try {
      Thread.sleep(10L);
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
    }
  }

  private void melee(AgilityMob target) {
    bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY));
  }

  private double hit(AgilityMob zombie) {
    return bench.adapt.post(new EntityDamageEvent(zombie, DamageCause.MAGIC, Id.minecraft("magic"), 8D,
        FinalDamage.IDENTITY)).damage();
  }

  private void noCooldown() {
    try {
      Field field = PairAbility.Config.class.getDeclaredField("cooldownMillisByLevel");
      field.setAccessible(true);
      field.set(handler().getConfig(), new long[]{0L, 0L, 0L});
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
  }

  private FrozenMoment moment() {
    return PairAbility.owned(FrozenMoment.ID, FrozenMoment.class);
  }

  private TimeWake handler() {
    return bench.handler("agility", "chronos", AbilitySlot.FIRST, TimeWake.class);
  }

  private void learn(int level) {
    bench.ability("agility", "chronos", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
