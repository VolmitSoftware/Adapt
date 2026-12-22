package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Blocking, second ability: Turning Palm turns a volley back and takes the archers' bows. */
class TurningPalmTest {
  private static final double ARROW_DAMAGE = 4D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving skeleton;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillBlocking.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    skeleton = mob("skeleton", 5.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private TurningPalm learn(int level) {
    bench.ability("unarmed", "blocking", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "blocking", AbilitySlot.SECOND, TurningPalm.class);
  }

  private FakeLiving mob(String type, double z) {
    FakeLiving mob = new FakeLiving(Id.minecraft(type), new Loc(bench.world, 0.5D, SignatureBench.Y, z));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    return bench.world.add(mob);
  }

  /** An arrow {@code z} blocks ahead of the player at chest height flying at the player. */
  private FakeProjectile arrow(double z) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 0.5D, SignatureBench.Y + 1.2D, z)));
    arrow.setVelocity(new Vec3(0D, 0D, -1.5D));
    arrow.setShooter(skeleton);
    arrow.setPickupRule(ArrowPickup.DISALLOWED);
    return arrow;
  }

  private EntityDamageByEntityEvent strike(FakeLiving victim, FakeProjectile arrow) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, arrow, arrow.shooter(), DamageCause.PROJECTILE,
        Id.minecraft("arrow"), ARROW_DAMAGE, false, null));
  }

  private FakeLiving archer(String type, String held, float dropChance) {
    FakeLiving mob = mob(type, 2.5D);
    mob.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool(held, 384));
    mob.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, dropChance);
    return mob;
  }

  @Test
  void aClapTurnsAnArrowBackAtItsShooterAsTheClappersOwn() {
    learn(1);
    FakeProjectile arrow = arrow(2.5D);

    moves.clap();

    assertThat(arrow.deflections()).isEqualTo(1);
    assertThat(arrow.shooter()).isSameAs(bench.player);
    assertThat(arrow.velocity().z()).isGreaterThan(0D);
    assertThat(arrow.velocity().length()).isCloseTo(1.5D, within(1.0E-9D));
  }

  @Test
  void theClapFiresWithNothingInFrontAndSpendsItsCooldown() {
    TurningPalm palm = learn(1);
    skeleton.teleport(new Loc(bench.world, 40D, SignatureBench.Y, 40D), null);

    moves.clap();

    assertThat(bench.ready(palm)).isFalse();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aPunchAtABlockOrAMissedSwingWithoutSneakingDoesNotFire() {
    TurningPalm palm = learn(1);
    FakeProjectile arrow = arrow(2.5D);
    bench.player.setSneaking(true);

    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND, FakeItem.empty(),
        bench.world.blockAt(0, SignatureBench.Y - 1, 1), BlockFace.UP, new Vec3(0.5D, SignatureBench.Y, 1.5D),
        UseResult.DENY, UseResult.DEFAULT));
    moves.swing();

    assertThat(arrow.deflections()).isZero();
    assertThat(bench.ready(palm)).isTrue();
  }

  @Test
  void aTurnedMobArrowHitsForFullDamageWithoutMirrorGuard() {
    learn(1);
    FakeProjectile arrow = arrow(2.5D);
    moves.clap();

    assertThat(strike(skeleton, arrow).damage()).isCloseTo(ARROW_DAMAGE, within(1.0E-9D));
  }

  @Test
  void mirrorGuardSetsTheShareAtItsOwnLevel() {
    learn(1);
    MirrorGuard guard = bench.upgrade("blocking", MirrorGuard.class, 3);
    FakeProjectile arrow = arrow(2.5D);
    moves.clap();

    assertThat(strike(skeleton, arrow).damage()).isCloseTo(ARROW_DAMAGE * guard.getReflectShare(3), within(1.0E-9D));
  }

  @Test
  void anArrowAPlayerFiredReturnsAtHalf() {
    learn(1);
    FakePlayer archer = bench.platform.player("Archer", 0.5D, SignatureBench.Y, 5.5D);
    FakeProjectile arrow = arrow(2.5D);
    arrow.setShooter(archer);
    moves.clap();

    assertThat(strike(skeleton, arrow).damage()).isCloseTo(ARROW_DAMAGE * 0.5D, within(1.0E-9D));
  }

  @Test
  void aTurnedShotIsNeverTurnedAgain() {
    TurningPalm palm = learn(1);
    FakeProjectile arrow = arrow(2.5D);
    moves.clap();
    PairCooldowns.set(palm, 0L);

    moves.clap();

    assertThat(arrow.deflections()).isEqualTo(1);
  }

  @Test
  void shotsOutsideTheConeOrStuckInABlockAreLeftAlone() {
    learn(1);
    FakeProjectile behind = arrow(-3D);
    FakeProjectile far = arrow(9D);
    FakeProjectile stuck = arrow(2.5D);
    stuck.setInBlock(true);

    moves.clap();

    assertThat(behind.deflections()).isZero();
    assertThat(far.deflections()).isZero();
    assertThat(stuck.deflections()).isZero();
  }

  @Test
  void theClappersOwnArrowIsNotTurned() {
    learn(1);
    FakeProjectile arrow = arrow(2.5D);
    arrow.setShooter(bench.player);

    moves.clap();

    assertThat(arrow.deflections()).isZero();
  }

  @Test
  void aTurnedShotThatStrikesAPlayerLocksTheirShieldAndOnlyThen() {
    learn(1);
    FakePlayer blocker = bench.platform.player("Blocker", 0.5D, SignatureBench.Y, 3.5D);
    blocker.setBlocking(true);
    FakeProjectile arrow = arrow(2.5D);

    moves.clap();
    assertThat(blocker.cooldownTicks(BlockingShields.SHIELD)).isZero();

    strike(blocker, arrow);

    assertThat(blocker.cooldownTicks(BlockingShields.SHIELD)).isEqualTo(20);
    assertThat(blocker.isBlocking()).isFalse();
  }

  @Test
  void theTopLevelLocksTheShieldForTwoSeconds() {
    learn(3);
    FakePlayer blocker = bench.platform.player("Blocker", 0.5D, SignatureBench.Y, 3.5D);
    FakeProjectile arrow = arrow(2.5D);

    moves.clap();
    strike(blocker, arrow);

    assertThat(blocker.cooldownTicks(BlockingShields.SHIELD)).isEqualTo(40);
  }

  @Test
  void theCooldownFallsWithTheLevel() {
    TurningPalm palm = learn(1);

    assertThat(palm.cooldownMillis(1)).isEqualTo(8_000L);
    assertThat(palm.cooldownMillis(2)).isEqualTo(6_000L);
    assertThat(palm.cooldownMillis(3)).isEqualTo(4_000L);
  }

  @Test
  void aClapTakesAHeldBowFromASkeletonAndGivesItBackAfterThreeSeconds() {
    learn(1);
    FakeLiving archer = archer("skeleton", "bow", 0.085F);

    moves.clap();

    assertThat(archer.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    bench.advance(59);
    assertThat(archer.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    bench.advance(1);
    assertThat(archer.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("bow"));
    assertThat(archer.equipmentDropChance(EquipmentSlot.MAIN_HAND)).isEqualTo(0.085F);
  }

  @Test
  void theTopLevelKeepsACrossbowOutForFiveSeconds() {
    learn(3);
    FakeLiving pillager = archer("pillager", "crossbow", 0.085F);

    moves.clap();
    bench.advance(99);
    assertThat(pillager.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    bench.advance(1);

    assertThat(pillager.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("crossbow"));
  }

  @Test
  void aTakenBowIsNeverDroppedOnTheGround() {
    learn(1);
    archer("skeleton", "bow", 1F);

    moves.clap();
    bench.advance(80);

    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void aSkeletonKilledWhileDisarmedDropsItsBowOnlyAtItsOwnChanceAndNeverWhenFarmed() {
    learn(1);
    FakeLiving sure = archer("skeleton", "bow", 1F);
    FakeLiving farmed = archer("skeleton", "bow", 1F);
    bench.adapt.post(new CreatureSpawnEvent(farmed, farmed.location(), CreatureSpawnEvent.Reason.SPAWNER));
    moves.clap();

    assertThat(die(sure)).anyMatch((ItemRef item) -> item.type().equals(Id.minecraft("bow")));
    assertThat(die(farmed)).isEmpty();
  }

  @Test
  void aClapShowsTheRippleAndKnocksTheBowToTheGround() {
    learn(1);
    FakeProjectile arrow = arrow(2.5D);
    archer("skeleton", "bow", 0.085F);
    try (UnarmedCueSpy spy = new UnarmedCueSpy()) {
      moves.clap();

      assertThat(spy.named("turning_palm")).singleElement().satisfies((UnarmedCueSpy.Sent ripple) -> {
        assertThat(ripple.args().integer("turned", -1)).isEqualTo(1);
        assertThat(ripple.args().number("reach", 0D)).isEqualTo(6.5D);
      });
      assertThat(spy.named("guard_break")).singleElement()
          .satisfies((UnarmedCueSpy.Sent knock) -> assertThat(knock.args().text("kind", "")).isEqualTo("bow"));
    }
    assertThat(arrow.deflections()).isEqualTo(1);
  }

  @Test
  void theKnockedBowArcsUpAndLandsFlatOnItsRestPoint() {
    Vec3 to = new Vec3(0.6D, -1.2D, 0D);
    assertThat(TurningPalm.flight(to, 0D).translation()).isEqualTo(Vec3.ZERO);
    assertThat(TurningPalm.flight(to, 1D).translation().distanceSquared(to)).isLessThan(1.0E-12D);
    assertThat(TurningPalm.flight(to, 0.5D).translation().y()).isGreaterThan(to.y() * 0.5D);
  }

  private List<ItemRef> die(FakeLiving mob) {
    mob.setDead(true);
    EntityDeathEvent death = bench.adapt.post(new EntityDeathEvent(mob, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
    return death.drops();
  }
}
