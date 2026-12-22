package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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

/** Ranged leading Blocking, third ability: Grudge Seeker turns blocked shots into one seeking, harder-hitting arrow. */
class GrudgeSeekerTest {
  private static final double Y = SignatureBench.Y;
  private static final double BASE = 10D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving skeleton;
  private GrudgeSeeker seeker;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillBlocking.class));
    archery = new Archery(bench);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    skeleton = MutationKit.zombie(bench.world, 0.5D, Y, 10.5D);
    bench.ability("ranged", "blocking", AbilitySlot.THIRD, 1);
    seeker = bench.handler("ranged", "blocking", AbilitySlot.THIRD, GrudgeSeeker.class);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBlockedShotArmsAGrudgeAndTheNextArrowHitsHarder() {
    blocked(skeleton, 1);

    FakeProjectile arrow = archery.loose();
    EntityDamageByEntityEvent hit = archery.hit(arrow, skeleton, BASE);

    assertThat(hit.damage()).isCloseTo(BASE * 1.2D, within(1.0E-9D));
    assertThat(bench.profile.getData().getStat("ranged.grudge-seeker.grudges-loaded")).isEqualTo(1D);
    assertThat(bench.profile.getData().getStat("ranged.grudge-seeker.grudge-shots")).isEqualTo(1D);
  }

  @Test
  void theNextArrowTurnsTowardAMobShooter() {
    blocked(skeleton, 1);

    FakeProjectile arrow = archery.loose(1F, new Vec3(1D, 0D, 0D));
    seeker.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().z()).isGreaterThan(0.1D);
    assertThat(arrow.velocity().length()).isCloseTo(Archery.FULL_DRAW_SPEED, within(1.0E-6D));
  }

  @Test
  void anArrowDoesNotSeekAPlayerShooterAndCarriesTheBonusWhereItIsAimed() {
    FakePlayer duelist = new FakePlayer("Duelist", new Loc(bench.world, 0.5D, Y, 10.5D));
    bench.world.add(duelist);
    blocked(duelist, 1);

    FakeProjectile arrow = archery.loose(1F, new Vec3(1D, 0D, 0D));
    seeker.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().z()).isZero();
    assertThat(archery.hit(arrow, duelist, BASE).damage()).isCloseTo(BASE * 1.2D, within(1.0E-9D));
  }

  @Test
  void playerGrudgesCapAtTwo() {
    FakePlayer duelist = new FakePlayer("Duelist", new Loc(bench.world, 0.5D, Y, 10.5D));
    bench.world.add(duelist);
    bench.kit.learn("ranged", "blocking", AbilitySlot.THIRD, 3);
    blocked(duelist, 5);

    FakeProjectile arrow = archery.loose();

    assertThat(archery.hit(arrow, duelist, BASE).damage()).isCloseTo(BASE * (1D + 2D * 0.4D), within(1.0E-9D));
  }

  @Test
  void aTapShotBelowHalfDrawKeepsTheGrudge() {
    blocked(skeleton, 2);

    FakeProjectile tap = archery.loose(0.3F, new Vec3(0D, 0D, 1D));
    FakeProjectile full = archery.loose();

    assertThat(archery.hit(tap, skeleton, BASE).damage()).isEqualTo(BASE);
    assertThat(archery.hit(full, skeleton, BASE).damage()).isCloseTo(BASE * 1.4D, within(1.0E-9D));
  }

  @Test
  void damageGrowsWithGrudgesUpToTheLevelCap() {
    blocked(skeleton, 7);
    FakeProjectile first = archery.loose();
    double capped = archery.hit(first, skeleton, BASE).damage();

    bench.kit.learn("ranged", "blocking", AbilitySlot.THIRD, 3);
    blocked(skeleton, 7);
    double top = archery.hit(archery.loose(), skeleton, BASE).damage();

    assertThat(capped).isCloseTo(BASE * (1D + 3D * 0.2D), within(1.0E-9D));
    assertThat(top).isCloseTo(BASE * (1D + 5D * 0.4D), within(1.0E-9D));
  }

  @Test
  void grudgesExpireTenSecondsAfterTheLastBlock() {
    blocked(skeleton, 1);
    bench.advance(150);
    blocked(skeleton, 1);
    bench.advance(150);
    assertThat(archery.hit(archery.loose(), skeleton, BASE).damage()).isCloseTo(BASE * 1.4D, within(1.0E-9D));

    blocked(skeleton, 1);
    bench.advance(210);
    assertThat(archery.hit(archery.loose(), skeleton, BASE).damage()).isEqualTo(BASE);
  }

  @Test
  void aShotWithNoLivingShooterArmsNothing() {
    FakeProjectile dispenser = bench.world.add(new FakeProjectile(Archery.ARROW, skeleton.location()));
    MirrorGuard.notifyBlocked(bench.player, new EntityDamageByEntityEvent(bench.player, dispenser, dispenser,
        DamageCause.PROJECTILE, Archery.ARROW, 4D, false, FinalDamage.IDENTITY));

    assertThat(archery.hit(archery.loose(), skeleton, BASE).damage()).isEqualTo(BASE);
    assertThat(bench.profile.getData().getStat("ranged.grudge-seeker.grudges-loaded")).isZero();
  }

  @Test
  void anArrowHitsHarderOnlyOnTheShooterItWasLoadedAgainst() {
    FakeLiving bystander = MutationKit.zombie(bench.world, 4.5D, Y, 10.5D);
    blocked(skeleton, 2);

    assertThat(archery.hit(archery.loose(), bystander, BASE).damage()).isEqualTo(BASE);
  }

  private void blocked(EntityRef shooter, int shots) {
    for (int shot = 0; shot < shots; shot++) {
      FakeProjectile arrow = bench.world.add(new FakeProjectile(Archery.ARROW, bench.player.location().add(0D, 1D, 0.5D)));
      arrow.setShooter(shooter);
      MirrorGuard.notifyBlocked(bench.player, new EntityDamageByEntityEvent(bench.player, arrow, shooter, DamageCause.PROJECTILE,
          Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
    }
  }
}
