package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.mutation.pairs.AfterHit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ExplosionPrimeEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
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

/** Rift leading Blocking, second ability: Rift Wall turns a planted Living Wall into a rift. */
class RiftWallTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private LivingWall livingWall;
  private FakeLiving shooter;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillBlocking.class));
    for (int x = -10; x <= 10; x++) {
      for (int z = -10; z <= 40; z++) {
        bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    shooter = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 20.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowHittingTheFrontComesBackAtItsShooterForTheLevelsShare() {
    List<BlockRef> glass = plant(1);
    FakeProjectile arrow = arrow(glass.get(0), -1.5D);

    ProjectileHitEvent hit = hitBlock(arrow, glass.get(0));
    bench.advance(2);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(arrow.shooter()).isSameAs(bench.player);
    assertThat(arrow.velocity().z()).isGreaterThan(0D);
    assertThat(damageOnShooter(arrow)).isCloseTo(3.6D, within(1.0E-9D));
  }

  @Test
  void anArrowTheGameSticksInTheGlassStillComesBackFromTheWall() {
    List<BlockRef> glass = plant(1);
    FakeProjectile arrow = arrow(glass.get(0), -1.5D);

    hitBlock(arrow, glass.get(0));
    AfterHit.stick(arrow);
    bench.advance(1);

    FakeProjectile back = AfterHit.only(bench, "arrow");
    assertThat(back.isInBlock()).isFalse();
    assertThat(back.location().z()).isGreaterThan(glass.get(0).z() + 1D);
    assertThat(back.velocity().z()).isGreaterThan(1D);
    assertThat(damageOnShooter(back)).isCloseTo(3.6D, within(1.0E-9D));
  }

  @Test
  void aFireballSpentOnTheWallComesBackWithoutBurstingThere() {
    List<BlockRef> glass = plant(1);
    FakeProjectile fireball = shot("fireball", glass.get(0), -1.5D);

    hitBlock(fireball, glass.get(0));
    ExplosionPrimeEvent atTheWall = AfterHit.burst(bench, fireball);
    bench.advance(1);

    assertThat(atTheWall.isCancelled()).isTrue();
    FakeProjectile back = AfterHit.only(bench, "fireball");
    assertThat(back.shooter()).isSameAs(bench.player);
    assertThat(back.velocity().z()).isGreaterThan(1D);
  }

  @Test
  void theTopLevelSendsArrowsBackAtFullDamage() {
    List<BlockRef> glass = plant(3);
    FakeProjectile arrow = arrow(glass.get(0), -1.5D);

    hitBlock(arrow, glass.get(0));
    bench.advance(1);

    assertThat(damageOnShooter(arrow)).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void theReturnedArrowIsTheSameEntityNotACopy() {
    List<BlockRef> glass = plant(1);
    FakeProjectile arrow = arrow(glass.get(0), -1.5D);
    int before = bench.world.entities().size();

    hitBlock(arrow, glass.get(0));
    bench.advance(1);

    assertThat(arrow.isValid()).isTrue();
    assertThat(bench.world.entities().size()).isEqualTo(before);
  }

  @Test
  void anArrowHittingTheBackOfTheWallIsLeftAlone() {
    List<BlockRef> glass = plant(1);
    FakeProjectile arrow = arrow(glass.get(0), 1.5D);

    ProjectileHitEvent hit = hitBlock(arrow, glass.get(0));

    assertThat(hit.isCancelled()).isFalse();
    assertThat(arrow.shooter()).isSameAs(shooter);
  }

  @Test
  void theOwnersOwnArrowsAreNotReturned() {
    List<BlockRef> glass = plant(1);
    FakeProjectile arrow = arrow(glass.get(0), -1.5D);
    arrow.setShooter(bench.player);

    assertThat(hitBlock(arrow, glass.get(0)).isCancelled()).isFalse();
  }

  @Test
  void aMobTouchingTheWallIsThrownBackAndSlowed() {
    List<BlockRef> glass = plant(1);
    FakeLiving zombie = touching(glass.get(0), 0.4D);
    double startZ = zombie.location().z();

    bench.advance(6);

    assertThat(zombie.location().z() - startZ).isBetween(4.5D, 8D);
    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void theTopLevelThrowsFurther() {
    List<BlockRef> glass = plant(3);
    FakeLiving zombie = touching(glass.get(0), 0.4D);
    double startZ = zombie.location().z();

    bench.advance(6);

    assertThat(zombie.location().z() - startZ).isBetween(8.5D, 12D);
  }

  @Test
  void aMobIsThrownAtMostOncePerSpacing() {
    List<BlockRef> glass = plant(1);
    FakeLiving zombie = touching(glass.get(0), 0.4D);
    bench.advance(6);
    Loc thrown = zombie.location();
    zombie.teleport(touchSpot(glass.get(0), 0.4D), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);

    bench.advance(10);

    assertThat(zombie.location().distance(touchSpot(glass.get(0), 0.4D))).isLessThan(0.5D);
    bench.advance(35);
    assertThat(zombie.location().z()).isGreaterThan(touchSpot(glass.get(0), 0.4D).z() + 3D);
    assertThat(thrown.z()).isGreaterThan(touchSpot(glass.get(0), 0.4D).z());
  }

  @Test
  void playersAreNeverThrown() {
    List<BlockRef> glass = plant(3);
    Loc at = touchSpot(glass.get(0), 0.4D);
    FakePlayer other = bench.platform.player("Passerby", at.x(), at.y(), at.z());

    bench.advance(10);

    assertThat(other.location().distance(at)).isLessThan(0.01D);
  }

  @Test
  void pickingTheWallUpEndsTheRift() {
    List<BlockRef> glass = plant(1);
    BlockRef cell = glass.get(0);
    FakeProjectile arrow = arrow(cell, -1.5D);
    bench.advance(11);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, null,
        bench.player.inventory().mainHand(), cell, BlockFace.NORTH, null, UseResult.DEFAULT, UseResult.DEFAULT));
    assertThat(livingWall.span(bench.player.uuid())).isNull();
    FakeLiving zombie = touching(cell, 0.4D);
    Loc at = zombie.location();

    bench.advance(10);

    assertThat(hitBlock(arrow, cell).isCancelled()).isFalse();
    assertThat(zombie.location().distance(at)).isLessThan(0.01D);
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsAPlainWall() {
    bench.kit.mutate("rift", "blocking");
    livingWall = bench.upgrade("blocking", LivingWall.class, 1);
    List<BlockRef> glass = plantWall();
    FakeProjectile arrow = arrow(glass.get(0), -1.5D);

    assertThat(hitBlock(arrow, glass.get(0)).isCancelled()).isFalse();
  }

  private double damageOnShooter(FakeProjectile arrow) {
    return bench.adapt.post(new EntityDamageByEntityEvent(shooter, arrow, bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 6D, false, FinalDamage.IDENTITY)).damage();
  }

  private List<BlockRef> plant(int level) {
    bench.ability("rift", "blocking", AbilitySlot.SECOND, level);
    assertThat(bench.handler("rift", "blocking", AbilitySlot.SECOND, RiftWall.class)).isNotNull();
    livingWall = bench.upgrade("blocking", LivingWall.class, 1);
    return plantWall();
  }

  private List<BlockRef> plantWall() {
    FakePlayer player = bench.player;
    player.setBlocking(true);
    player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(player, true));
    bench.advance(25);
    player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(player, false));
    player.setBlocking(false);
    LivingWall.Span span = livingWall.span(player.uuid());
    assertThat(span).isNotNull();
    return span.blocks();
  }

  private FakeProjectile arrow(BlockRef cell, double vz) {
    return shot("arrow", cell, vz);
  }

  private FakeProjectile shot(String type, BlockRef cell, double vz) {
    Loc at = new Loc(bench.world, cell.x() + 0.5D, cell.y() + 0.5D, cell.z() + (vz < 0D ? 1.1D : -0.1D));
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft(type), at));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(0D, 0D, vz));
    return arrow;
  }

  private ProjectileHitEvent hitBlock(FakeProjectile arrow, BlockRef cell) {
    return bench.adapt.post(new ProjectileHitEvent(arrow, null, cell, vzFace(arrow)));
  }

  private static BlockFace vzFace(FakeProjectile arrow) {
    return arrow.velocity().z() < 0D ? BlockFace.SOUTH : BlockFace.NORTH;
  }

  /** The spot in front of the wall, {@code gap} blocks from the glass face, standing on the floor. */
  private Loc touchSpot(BlockRef cell, double gap) {
    return new Loc(bench.world, cell.x() + 0.5D, cell.y(), cell.z() + 1D + gap);
  }

  private FakeLiving touching(BlockRef cell, double gap) {
    Loc at = touchSpot(cell, gap);
    return MutationKit.zombie(bench.world, at.x(), at.y(), at.z());
  }
}
