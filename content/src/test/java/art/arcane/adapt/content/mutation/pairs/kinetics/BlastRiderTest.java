package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Nether, third ability: Blast Rider turns explosions into height and returns fireballs. */
class BlastRiderTest {
  private static final int Y = SignatureBench.Y;
  private static final double EPS = 1.0E-6D;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "nether", SkillNether.class);
    k.holdMace();
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aCreeperBlastDealsNoDamageAndThrowsYouAtLeastSixBlocksHigh() {
    k.learn(AbilitySlot.THIRD, 1, BlastRider.class);
    FakeLiving creeper = entity("creeper", 3D);

    EntityDamageEvent blast = explosion(creeper, creeper, 10D);
    k.bench.advance(2);

    assertThat(blast.damage()).isZero();
    assertThat(k.bench.player.velocity().y()).isGreaterThanOrEqualTo(ThreshingWind.launchSpeed(6D) - EPS);
  }

  @Test
  void aBlastAPlayerCausedStillDealsHalf() {
    k.learn(AbilitySlot.THIRD, 1, BlastRider.class);
    FakeLiving tnt = entity("tnt", 3D);
    FakePlayer lighter = k.bench.platform.player("Lighter", 5D, Y, 5D);
    FakeLiving crystal = entity("end_crystal", 3D);

    EntityDamageEvent lit = explosion(tnt, lighter, 10D);
    k.bench.advance(45);
    EntityDamageEvent struck = explosion(crystal, crystal, 10D);
    k.bench.advance(45);
    EntityDamageEvent bed = k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.BLOCK_EXPLOSION,
        Id.minecraft("bad_respawn_point"), 10D, FinalDamage.IDENTITY));

    assertThat(lit.damage()).isCloseTo(5D, within(EPS));
    assertThat(struck.damage()).isCloseTo(5D, within(EPS));
    assertThat(bed.damage()).isCloseTo(5D, within(EPS));
  }

  @Test
  void twoBlastsWithinTwoSecondsLaunchOnce() {
    k.learn(AbilitySlot.THIRD, 1, BlastRider.class);
    FakeLiving creeper = entity("creeper", 3D);
    explosion(creeper, creeper, 10D);
    k.bench.advance(2);
    k.bench.player.setVelocity(Vec3.ZERO);

    EntityDamageEvent second = explosion(creeper, creeper, 10D);
    k.bench.advance(2);

    assertThat(second.damage()).isZero();
    assertThat(k.bench.player.velocity().y()).isZero();
    k.bench.advance(40);
    explosion(creeper, creeper, 10D);
    k.bench.advance(2);
    assertThat(k.bench.player.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void theHeightIsCappedAndAHigherLevelRidesHigher() {
    k.learn(AbilitySlot.THIRD, 1, BlastRider.class);
    FakeLiving creeper = entity("creeper", 3D);
    k.bench.player.setVelocity(new Vec3(0D, 5D, 0D));
    explosion(creeper, creeper, 10D);
    k.bench.advance(2);
    double capped = k.bench.player.velocity().y();
    assertThat(capped).isCloseTo(ThreshingWind.launchSpeed(10D), within(EPS));
    stop();

    start();
    k.learn(AbilitySlot.THIRD, 3, BlastRider.class);
    FakeLiving again = entity("creeper", 3D);
    explosion(again, again, 10D);
    k.bench.advance(2);

    assertThat(k.bench.player.velocity().y()).isGreaterThan(ThreshingWind.launchSpeed(6D) + EPS);
  }

  @Test
  void theNextSmashAddsFourPerBlastPowerAndSetsItsTargetAlightOnce() {
    k.learn(AbilitySlot.THIRD, 1, BlastRider.class);
    FakeLiving creeper = entity("creeper", 3D);
    FakeLiving target = k.zombie(1.5D, 0.5D);
    FakeLiving other = k.zombie(4.5D, 0.5D);
    explosion(creeper, creeper, 10D);
    k.bench.advance(2);

    k.smash(target, 3F);
    k.smash(other, 3F);

    assertThat(target.health()).isCloseTo(target.maxHealth() - 12D, within(EPS));
    assertThat(target.fireTicks()).isGreaterThanOrEqualTo(80);
    assertThat(other.health()).isCloseTo(other.maxHealth(), within(EPS));
  }

  @Test
  void theSmashBonusLapsesAfterFiveSeconds() {
    k.learn(AbilitySlot.THIRD, 1, BlastRider.class);
    FakeLiving creeper = entity("creeper", 3D);
    FakeLiving target = k.zombie(1.5D, 0.5D);
    explosion(creeper, creeper, 10D);
    k.bench.advance(110);

    k.smash(target, 3F);

    assertThat(target.health()).isCloseTo(target.maxHealth(), within(EPS));
  }

  @Test
  void aBlazeFireballIsReturnedBySwingingAtItAndHomesOnTheShooterWithinThirtyDegrees() {
    k.learn(AbilitySlot.THIRD, 1, BlastRider.class);
    FakeLiving blaze = k.bench.world.add(new FakeLiving(Id.minecraft("blaze"),
        new Loc(k.bench.world, 0.5D, Y + 1.5D, 9D)));
    FakeProjectile shot = fireball("small_fireball", blaze, 0.5D, Y + 1.6D, 2D);

    k.bench.adapt.post(new PlayerAnimationEvent(k.bench.player, PlayerAnimationEvent.Animation.ARM_SWING));

    assertThat(shot.shooter()).isSameAs(k.bench.player);
    Vec3 heading = shot.velocity().normalize();
    Vec3 toBlaze = blaze.location().position().add(0D, blaze.height() * 0.5D, 0D)
        .subtract(shot.location().position()).normalize();
    assertThat(heading.dot(toBlaze)).isGreaterThan(Math.cos(Math.toRadians(1D)));
  }

  @Test
  void aSwingWithoutAMaceOrSpearReturnsNothing() {
    k.learn(AbilitySlot.THIRD, 1, BlastRider.class);
    k.bench.player.holding(art.arcane.adapt.testkit.FakeItem.of("stick"));
    FakeLiving blaze = k.bench.world.add(new FakeLiving(Id.minecraft("blaze"),
        new Loc(k.bench.world, 0.5D, Y + 1.5D, 9D)));
    FakeProjectile shot = fireball("small_fireball", blaze, 0.5D, Y + 1.6D, 2D);

    k.bench.adapt.post(new PlayerAnimationEvent(k.bench.player, PlayerAnimationEvent.Animation.ARM_SWING));

    assertThat(shot.shooter()).isSameAs(blaze);
  }

  @Test
  void aGhastFireballHitByTheMaceFliesBackAtItsShooter() {
    k.learn(AbilitySlot.THIRD, 1, BlastRider.class);
    FakeLiving ghast = k.bench.world.add(new FakeLiving(Id.minecraft("ghast"),
        new Loc(k.bench.world, 0.5D, Y + 1.5D, 9D)));
    FakeProjectile shot = fireball("fireball", ghast, 0.5D, Y + 1.6D, 2D);

    EntityDamageByEntityEvent hit = k.bench.adapt.post(new EntityDamageByEntityEvent(shot, k.bench.player,
        k.bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isTrue();
    assertThat(shot.shooter()).isSameAs(k.bench.player);
    assertThat(shot.velocity().z()).isGreaterThan(0D);
  }

  @Test
  void aReturnedBlastBreaksNoBlocksWhereItsThrowerCannotBuild() {
    k.learn(AbilitySlot.THIRD, 1, BlastRider.class);
    FakeLiving ghast = k.bench.world.add(new FakeLiving(Id.minecraft("ghast"),
        new Loc(k.bench.world, 0.5D, Y + 1.5D, 9D)));
    FakeProjectile shot = fireball("fireball", ghast, 0.5D, Y + 1.6D, 2D);
    k.bench.adapt.post(new EntityDamageByEntityEvent(shot, k.bench.player, k.bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
    BlockRef claimed = k.bench.world.blockAt(3, Y - 1, 3);
    BlockRef open = k.bench.world.blockAt(5, Y - 1, 5);
    Protector claim = new ClaimedBlock(claimed);
    AdaptApi.protection().register(claim);
    EntityExplodeEvent blast;
    try {
      blast = k.bench.adapt.post(new EntityExplodeEvent(shot, shot.location(), List.of(claimed, open), 1F));
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(blast.blocks()).doesNotContain(claimed).contains(open);
  }

  private FakeLiving entity(String type, double x) {
    return k.bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(k.bench.world, x, Y, 0.5D)));
  }

  /** Vanilla names every blast with a known source player_explosion, a creeper's own included. */
  private EntityDamageEvent explosion(FakeLiving damager, EntityRef causing, double amount) {
    return k.bench.adapt.post(new EntityDamageByEntityEvent(k.bench.player, damager, causing,
        DamageCause.ENTITY_EXPLOSION, Id.minecraft("player_explosion"), amount, false, FinalDamage.IDENTITY));
  }

  private FakeProjectile fireball(String type, FakeLiving shooter, double x, double y, double z) {
    FakeProjectile shot = new FakeProjectile(Id.minecraft(type), new Loc(k.bench.world, x, y, z));
    shot.setShooter(shooter);
    shot.setVelocity(new Vec3(0D, 0D, -1D));
    return k.bench.world.add(shot);
  }

  /** A claim that lets nobody break one block. */
  private static final class ClaimedBlock implements Protector {
    private final BlockRef block;

    private ClaimedBlock(BlockRef block) {
      this.block = block;
    }

    @Override
    public String name() {
      return "claimed-block";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                          @Nullable Id adaptation) {
      return check != ProtectionCheck.BLOCK_BREAK || location.blockX() != block.x() || location.blockY() != block.y()
          || location.blockZ() != block.z();
    }
  }
}
