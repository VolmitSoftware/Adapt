package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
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

/** Hunter leading Rift, third ability: Pearl Snare rifts a pearl thrown toward a snared mob to land behind it. */
class PearlSnareTest {
  private static final Vec3 TOWARD = new Vec3(0D, 0.4D, 1.5D);
  private static final Vec3 AWAY = new Vec3(0D, 0.4D, -1.5D);
  private static final double LANDING_Z = 4.5D;

  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "rift", SkillRift.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aPearlThrownTowardTheSnaredMobLandsYouBehindIt() {
    hunter.learn(AbilitySlot.THIRD, 1);
    HunterMob zombie = snaredZombie(8.5D);

    throwPearl(TOWARD);
    Loc to = land().to();

    assertThat(to.z()).as("behind the zombie, away from where you stood").isGreaterThan(zombie.location().z());
    assertThat(to.distance(zombie.location())).isLessThan(2.5D);
    assertThat(to.direction().z()).as("facing the zombie").isNegative();
  }

  @Test
  void theRiftOpensWhereYouArriveWithTheCordBackToTheMob() {
    hunter.learn(AbilitySlot.THIRD, 1);
    HunterMob zombie = snaredZombie(8.5D);
    List<AdaptEffectEvent> rifts = hunter.cues(HunterPairCues.SNARE_RIFT);

    throwPearl(TOWARD);
    Loc to = land().to();

    assertThat(rifts).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.location().position()).isEqualTo(to.position());
      assertThat(event.args().vector("mob", Vec3.ZERO)).isEqualTo(zombie.location().position());
    });
  }

  @Test
  void aPearlThrownAwayLeavesTheLandingAloneAndKeepsTheTag() {
    hunter.learn(AbilitySlot.THIRD, 1);
    HunterMob zombie = snaredZombie(8.5D);

    throwPearl(AWAY);
    assertThat(land().to().z()).isEqualTo(LANDING_Z);

    throwPearl(TOWARD);
    assertThat(land().to().z()).isGreaterThan(zombie.location().z());
  }

  @Test
  void theSnaredMobIsNeverMoved() {
    hunter.learn(AbilitySlot.THIRD, 3);
    HunterMob zombie = snaredZombie(8.5D);
    Loc before = zombie.location();

    FakeProjectile pearl = throwPearl(TOWARD);
    hunter.bench.adapt.post(new ProjectileHitEvent(pearl, null, null, null));
    land();

    assertThat(zombie.location()).isEqualTo(before);
  }

  @Test
  void aTagPastItsTimeDoesNothing() {
    hunter.learn(AbilitySlot.THIRD, 1);
    HunterBench.Clock clock = hunter.clock();
    snaredZombie(8.5D);
    clock.advance(20_001L);

    throwPearl(TOWARD);

    assertThat(land().to().z()).isEqualTo(LANDING_Z);
  }

  @Test
  void aMobBeyondReachDoesNothing() {
    hunter.learn(AbilitySlot.THIRD, 1);
    floor(40.5D);
    HunterMob zombie = hunter.zombie(0.5D, 40.5D);
    hunter.snared(zombie);

    throwPearl(TOWARD);

    assertThat(land().to().z()).isEqualTo(LANDING_Z);
  }

  @Test
  void aBlockedDestinationFallsBackToTheLanding() {
    hunter.learn(AbilitySlot.THIRD, 1);
    hunter.snared(hunter.zombie(0.5D, 8.5D));

    throwPearl(TOWARD);

    assertThat(land().to().z()).isEqualTo(LANDING_Z);
  }

  @Test
  void aProtectedDestinationFallsBackToTheLanding() {
    hunter.learn(AbilitySlot.THIRD, 1);
    snaredZombie(8.5D);
    throwPearl(TOWARD);
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claim";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                            @Nullable Id adaptation) {
        return check != ProtectionCheck.REGION || location.z() < 6D;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      assertThat(land().to().z()).isEqualTo(LANDING_Z);
    } finally {
      AdaptApi.protection().unregister(claim);
    }
  }

  @Test
  void aCaughtPlayerIsNeverTagged() {
    hunter.learn(AbilitySlot.THIRD, 3);
    floor(8.5D);
    FakePlayer rival = hunter.bench.world.add(new FakePlayer("Rival", new Loc(hunter.bench.world, 0.5D, SignatureBench.Y, 8.5D)));
    hunter.snared(rival);

    throwPearl(TOWARD);

    assertThat(land().to().z()).isEqualTo(LANDING_Z);
  }

  @Test
  void theTagIsUsedOnce() {
    hunter.learn(AbilitySlot.THIRD, 3);
    HunterMob zombie = snaredZombie(8.5D);
    throwPearl(TOWARD);
    assertThat(land().to().z()).isGreaterThan(zombie.location().z());

    throwPearl(TOWARD);

    assertThat(land().to().z()).isEqualTo(LANDING_Z);
  }

  private HunterMob snaredZombie(double z) {
    floor(z);
    HunterMob zombie = hunter.zombie(0.5D, z);
    hunter.snared(zombie);
    return zombie;
  }

  /** Stone under a 7 by 7 patch around {@code (0.5, z)}. */
  private void floor(double z) {
    int centre = (int) Math.floor(z);
    for (int x = -3; x <= 3; x++) {
      for (int dz = -3; dz <= 3; dz++) {
        hunter.bench.world.set(x, SignatureBench.Y - 1, centre + dz, "stone");
      }
    }
  }

  private FakeProjectile throwPearl(Vec3 velocity) {
    FakeProjectile pearl = hunter.bench.world.add(new FakeProjectile(Id.minecraft("ender_pearl"),
        new Loc(hunter.bench.world, 0.5D, SignatureBench.Y + 1.5D, 0.5D)));
    pearl.setShooter(hunter.bench.player);
    pearl.setVelocity(velocity);
    hunter.bench.platform.host().track(pearl);
    hunter.bench.adapt.post(new ProjectileLaunchEvent(pearl));
    return pearl;
  }

  /** The pearl teleports the player to its vanilla landing spot; the posted event with where they will arrive. */
  private PlayerTeleportEvent land() {
    return hunter.bench.adapt.post(new PlayerTeleportEvent(hunter.bench.player, hunter.bench.player.location(),
        new Loc(hunter.bench.world, 0.5D, SignatureBench.Y, LANDING_Z), TeleportCause.ENDER_PEARL));
  }
}
