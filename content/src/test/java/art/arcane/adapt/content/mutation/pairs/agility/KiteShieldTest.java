package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.pairs.AfterHit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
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

/** Agility leading Blocking, second ability: Kite Shield sends shots on a raised shield in the air back at the shooter. */
class KiteShieldTest {
  private static final DataKey<Double> FACTOR = DataKey.adapt("returned-factor", DataCodecs.DOUBLE);

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aShotOnTheRaisedShieldInTheAirFliesBackAtTheShooter() {
    learn(1);
    guardInTheAir();
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 8.5D);
    FakeProjectile arrow = arrow(skeleton);

    EntityDamageByEntityEvent hit = shoot(arrow, skeleton);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(arrow.velocity().z()).isGreaterThan(0.5D);
    assertThat(arrow.shooter()).isSameAs(bench.player);
    assertThat(arrow.pickupRule()).isEqualTo(ArrowPickup.DISALLOWED);
    assertThat(arrow.data().get(FACTOR)).isEqualTo(1.0D);
  }

  @Test
  void theReturnedArrowKeepsItsSpeedAfterTheGameDropsItOffTheShield() {
    learn(1);
    guardInTheAir();
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 8.5D);
    FakeProjectile arrow = arrow(skeleton);

    shoot(arrow, skeleton);
    AfterHit.dropOff(arrow);
    bench.advance(1);

    assertThat(arrow.velocity().z()).isGreaterThan(1D);
  }

  @Test
  void aBlazesFireballComesBackThoughTheShieldSpentIt() {
    learn(3);
    guardInTheAir();
    AgilityMob blaze = AgilityMob.at(bench, "blaze", 0.5D, 8.5D);
    FakeProjectile charge = shot("small_fireball", blaze);

    shoot(charge, blaze);
    charge.remove();
    bench.advance(1);

    FakeProjectile back = AfterHit.only(bench, "small_fireball");
    assertThat(back.velocity().z()).isGreaterThan(1D);
    assertThat(back.shooter()).isSameAs(bench.player);
    assertThat(back.data().get(FACTOR)).isEqualTo(1.5D);
  }

  @Test
  void theReturnHitsHarderAtHigherLevels() {
    learn(3);
    guardInTheAir();
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 8.5D);
    FakeProjectile arrow = arrow(skeleton);

    shoot(arrow, skeleton);

    assertThat(arrow.data().get(FACTOR)).isEqualTo(1.5D);
  }

  @Test
  void onlyWhileAirborne() {
    learn(3);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.setBlocking(true);
    bench.player.setOnGround(true);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 8.5D);
    FakeProjectile arrow = arrow(skeleton);

    EntityDamageByEntityEvent hit = shoot(arrow, skeleton);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(arrow.shooter()).isSameAs(skeleton);
  }

  @Test
  void aShotFromBehindIsNotOnTheShield() {
    learn(3);
    guardInTheAir();
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, -8.5D);

    assertThat(shoot(arrow(skeleton), skeleton).isCancelled()).isFalse();
  }

  @Test
  void aReturnHandsBackOneSkyrunnerChargeAtMostOncePerSpacing() {
    learn(1);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    AgilityParents.sprintJump(bench);
    int full = AgilityMoves.airCharges(bench.player);
    AgilityParents.leftClickAir(bench);
    int spent = AgilityMoves.airCharges(bench.player);
    bench.player.setBlocking(true);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 8.5D);

    shoot(arrow(skeleton), skeleton);
    int refunded = AgilityMoves.airCharges(bench.player);
    bench.player.setBlocking(false);
    AgilityParents.leftClickAir(bench);
    bench.player.setBlocking(true);
    int again = AgilityMoves.airCharges(bench.player);
    shoot(arrow(skeleton), skeleton);

    assertThat(spent).isLessThan(full);
    assertThat(refunded).isEqualTo(spent + 1);
    assertThat(AgilityMoves.airCharges(bench.player)).isEqualTo(again);
  }

  @Test
  void theReturnKeepsMomentumAndTheRun() {
    learn(2);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    AgilityParents.topSpeed(bench);
    double top = AgilityMoves.runBonus(bench.player);
    ItemRef shield = FakeItem.tool("shield", 336);
    bench.player.inventory().setOffHand(shield);
    bench.player.setOnGround(false);
    Vec3 momentum = new Vec3(0D, 0.1D, 0.6D);
    bench.player.setVelocity(momentum);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND, shield, null, null,
        null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setBlocking(true);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 8.5D);

    shoot(arrow(skeleton), skeleton);
    bench.player.setSprinting(false);
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, false));

    assertThat(bench.player.velocity()).isEqualTo(momentum);
    assertThat(AgilityMoves.runBonus(bench.player)).isEqualTo(top).isPositive();
  }

  @Test
  void withoutTheMutationTheShotIsLeftAlone() {
    guardInTheAir();
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 8.5D);

    assertThat(shoot(arrow(skeleton), skeleton).isCancelled()).isFalse();
  }

  private void guardInTheAir() {
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.setOnGround(false);
    bench.player.setBlocking(true);
  }

  private FakeProjectile arrow(FakeLiving shooter) {
    return shot("arrow", shooter);
  }

  private FakeProjectile shot(String type, FakeLiving shooter) {
    double side = Math.signum(shooter.location().z() - bench.player.location().z());
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft(type),
        bench.player.location().add(0D, 1.2D, 0.5D * side)));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(0D, 0D, -1.5D * side));
    return arrow;
  }

  private EntityDamageByEntityEvent shoot(FakeProjectile arrow, FakeLiving shooter) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
  }

  private void learn(int level) {
    bench.ability("agility", "blocking", AbilitySlot.SECOND, level);
  }
}
