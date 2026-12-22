package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.ToolKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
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

/** Ranged leading Blocking, first ability: Pavise Archer keeps the off-hand shield up while you draw. */
class PaviseArcherTest {
  private static final double Y = SignatureBench.Y;
  private static final Vec3 TOWARD_PLAYER = new Vec3(0D, 0D, -2D);

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving skeleton;
  private FakeItem shield;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillBlocking.class));
    new Archery(bench);
    shield = FakeItem.tool("shield", 336);
    bench.player.inventory().setOffHand(shield);
    skeleton = MutationKit.zombie(bench.world, 0.5D, Y, 8.5D);
    bench.player.setVelocity(Vec3.ZERO);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMobArrowFromTheFrontIsBlockedWhileDrawingAndWearsTheShield() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 1);
    draw();

    EntityDamageByEntityEvent hit = arrowFrom(skeleton, TOWARD_PLAYER, 0);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(shield.damage()).isEqualTo(6);
    assertThat(bench.profile.getData().getStat("ranged.pavise-archer.shots-blocked")).isEqualTo(1D);
  }

  @Test
  void anArrowFromBehindIsNotBlocked() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 1);
    draw();
    FakeLiving behind = MutationKit.zombie(bench.world, 0.5D, Y, -8.5D);

    EntityDamageByEntityEvent hit = arrowFrom(behind, new Vec3(0D, 0D, 2D), 0);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(shield.damage()).isZero();
  }

  @Test
  void anArrowWithoutDrawingLands() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 1);

    assertThat(arrowFrom(skeleton, TOWARD_PLAYER, 0).isCancelled()).isFalse();
  }

  @Test
  void noShieldMeansNoCover() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 1);
    bench.player.inventory().setOffHand(FakeItem.empty());
    draw();

    assertThat(arrowFrom(skeleton, TOWARD_PLAYER, 0).isCancelled()).isFalse();
  }

  @Test
  void aSecondPlayerArrowWithinTheRestGetsThroughButMobArrowsStillBlock() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 1);
    draw();
    FakePlayer duelist = duelist();

    assertThat(arrowFrom(duelist, TOWARD_PLAYER, 0).isCancelled()).isTrue();
    bench.advance(10);
    assertThat(arrowFrom(duelist, TOWARD_PLAYER, 0).isCancelled()).isFalse();
    assertThat(arrowFrom(skeleton, TOWARD_PLAYER, 0).isCancelled()).isTrue();
    bench.advance(30);
    assertThat(arrowFrom(duelist, TOWARD_PLAYER, 0).isCancelled()).isTrue();
  }

  @Test
  void aHigherLevelShortensTheRest() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 3);
    draw();
    FakePlayer duelist = duelist();

    assertThat(arrowFrom(duelist, TOWARD_PLAYER, 0).isCancelled()).isTrue();
    bench.advance(25);
    assertThat(arrowFrom(duelist, TOWARD_PLAYER, 0).isCancelled()).isTrue();
  }

  @Test
  void aPiercingBoltPassesTheShield() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 1);
    draw();

    assertThat(arrowFrom(skeleton, TOWARD_PLAYER, 2).isCancelled()).isFalse();
    assertThat(shield.damage()).isZero();
  }

  @Test
  void meleeFromTheFrontIsReducedByLevel() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 1);
    draw();
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, Y, 1.5D);

    EntityDamageByEntityEvent first = strike(zombie);
    bench.kit.learn("ranged", "blocking", AbilitySlot.FIRST, 3);
    EntityDamageByEntityEvent third = strike(zombie);

    assertThat(first.isCancelled()).isFalse();
    assertThat(first.damage()).isCloseTo(4D * 0.5D, within(1.0E-9D));
    assertThat(third.damage()).isCloseTo(4D * 0.2D, within(1.0E-9D));
    assertThat(shield.damage()).isEqualTo(2 + 4);
  }

  @Test
  void meleeFromBehindIsNotReduced() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 3);
    draw();

    assertThat(strike(MutationKit.zombie(bench.world, 0.5D, Y, -1.5D)).damage()).isEqualTo(4D);
  }

  @Test
  void anAxeHitDisablesTheShieldAsVanillaDoes() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 1);
    draw();
    FakeLiving raider = MutationKit.zombie(bench.world, 0.5D, Y, 1.5D);
    raider.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_axe").withToolActions(ToolKind.AXE));

    EntityDamageByEntityEvent hit = strike(raider);

    assertThat(hit.damage()).isCloseTo(2D, within(1.0E-9D));
    assertThat(bench.player.hasCooldown(shield.type())).isTrue();
    assertThat(arrowFrom(skeleton, TOWARD_PLAYER, 0).isCancelled()).isFalse();
  }

  @Test
  void theDrawStartIsMirrorGuardsRaise() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 1);
    bench.upgrade("blocking", MirrorGuard.class, 1);
    draw();
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, Y, 1.5D);

    EntityDamageByEntityEvent unraised = strike(zombie);
    rightClickBow();
    EntityDamageByEntityEvent raised = strike(zombie);

    assertThat(unraised.isCancelled()).isFalse();
    assertThat(raised.isCancelled()).isTrue();
    assertThat(bench.profile.getData().getStat("blocking.mirror-guard.hits-negated")).isEqualTo(1D);
  }

  private void draw() {
    bench.player.setActiveItem(bench.player.inventory().mainHand());
  }

  private void rightClickBow() {
    ItemRef bow = bench.player.inventory().mainHand();
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, bow, null, null, null,
        UseResult.DENY, UseResult.DEFAULT));
  }

  private FakePlayer duelist() {
    return new FakePlayer("Duelist", new Loc(bench.world, 0.5D, Y, 8.5D));
  }

  private EntityDamageByEntityEvent arrowFrom(EntityRef shooter, Vec3 velocity, int pierce) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Archery.ARROW, bench.player.location().add(0D, 1D, 0.5D)));
    arrow.setShooter(shooter);
    arrow.setVelocity(velocity);
    arrow.setPierceLevel(pierce);
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, shooter, DamageCause.PROJECTILE, Archery.ARROW, 6D,
        false, FinalDamage.IDENTITY));
  }

  private EntityDamageByEntityEvent strike(FakeLiving attacker) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
