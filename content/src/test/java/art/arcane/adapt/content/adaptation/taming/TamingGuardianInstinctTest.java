package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.content.mutation.pairs.taming.TamingCueSpy;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.StandInBolts;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** Guardian Instinct pays for shots a pet takes from a real attacker, never for the owner's own arrows; only uncollectable shots become bolts. */
class TamingGuardianInstinctTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private FakeLiving wolf;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        platform.world().set(x, 60, z, "stone");
      }
    }
    player = platform.player("Packmaster", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTaming.class));
    profile = adapt.join(player);
    TamingGuardianInstinct guardian = adapt.core().getAdaptServer().getSkillRegistry().getSkill("taming").getAdaptations()
        .stream().filter(TamingGuardianInstinct.class::isInstance).map(TamingGuardianInstinct.class::cast).findFirst()
        .orElseThrow();
    guardian.getConfig().interceptChanceBase = 1D;
    guardian.getConfig().maxInterceptChance = 1D;
    profile.getData().getSkillLine("taming").setAdaptation(guardian, guardian.getMaxLevel());
    wolf = platform.world().add(new FakeLiving(Id.minecraft("wolf"), new Loc(platform.world(), 2.5D, 61D, 0.5D)));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(player.uuid());
    wolf.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wolf.setHealth(20D);
    platform.host().track(wolf);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aShotFromAMobPaysXp() {
    double before = xp();

    EntityDamageByEntityEvent hit = shot(MutationKit.zombie(platform.world(), 0.5D, 61D, 8.5D));

    assertThat(hit.isCancelled()).isTrue();
    assertThat(xp()).isGreaterThan(before);
  }

  @Test
  void theOwnersOwnArrowPaysNothing() {
    double before = xp();

    EntityDamageByEntityEvent hit = shot(player);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(xp()).isEqualTo(before);
  }

  @Test
  void aCollectableArrowIsNeverTurnedIntoABolt() {
    try (StandInBolts bolts = StandInBolts.install()) {
      shot(platform.player("Archer", 0.5D, 61D, 8.5D));

      assertThat(bolts.requests()).isZero();
    }
  }

  @Test
  void aMobsUncollectableArrowStillFliesIntoThePet() {
    try (StandInBolts bolts = StandInBolts.install()) {
      shot(MutationKit.zombie(platform.world(), 0.5D, 61D, 8.5D));

      assertThat(bolts.requests()).isEqualTo(1);
    }
  }

  @Test
  void aShotThatStaysInTheWorldOnlyMakesThePetYelp() {
    try (TamingCueSpy cues = new TamingCueSpy()) {
      shot(platform.player("Archer", 0.5D, 61D, 8.5D));
      assertThat(cues.named("guard_hit")).as("still leaping").isEmpty();
      platform.scheduler().advance(6);

      assertThat(cues.named("guard_hit")).hasSize(1);
      assertThat(cues.named("guard_hit").getFirst().entity()).isEqualTo(wolf);
      assertThat(cues.named("guard_catch")).isEmpty();
    }
  }

  @Test
  void theBoltCaughtByThePetSendsTheCatchWithTheProjectileOnce() {
    try (CatchingBolts bolts = CatchingBolts.install(); TamingCueSpy cues = new TamingCueSpy()) {
      shot(MutationKit.zombie(platform.world(), 0.5D, 61D, 8.5D));
      assertThat(cues.named("guard_catch")).isEmpty();
      assertThat(cues.named("guard_hit")).isEmpty();
      Bolt bolt = mock(Bolt.class);
      Loc at = wolf.location();

      bolts.spec.onHit().accept(new BoltHit(bolt, player, null, at, new Vec3(0D, 0D, -1D), 0, false));
      bolts.spec.onHit().accept(new BoltHit(bolt, wolf, null, at, new Vec3(0D, 0D, -1D), 0, true));

      assertThat(cues.named("guard_catch")).hasSize(1);
      assertThat(cues.named("guard_catch").getFirst().args().id("item", null)).isEqualTo(Id.minecraft("arrow"));
    }
  }

  /** A bolt port that takes every projectile and keeps the last spec, so a test can strike with it. */
  private static final class CatchingBolts implements BoltPort, AutoCloseable {
    private BoltSpec spec;

    static CatchingBolts install() {
      CatchingBolts port = new CatchingBolts();
      AdaptPorts.install(BoltPort.class, port);
      return port;
    }

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public Optional<Bolt> adopt(ProjectileRef projectile, BoltSpec spec) {
      this.spec = spec;
      return Optional.of(mock(Bolt.class));
    }

    @Override
    public Optional<Bolt> fire(EntityRef shooter, Loc from, Vec3 velocity, BoltSpec spec) {
      this.spec = spec;
      return Optional.of(mock(Bolt.class));
    }

    @Override
    public void close() {
      AdaptPorts.uninstall(BoltPort.class);
    }
  }

  private EntityDamageByEntityEvent shot(EntityRef shooter) {
    FakeProjectile arrow = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), new Loc(platform.world(), 0.5D, 62D, 2.5D)));
    arrow.setShooter(shooter);
    arrow.setPickupRule(shooter instanceof FakePlayer ? ArrowPickup.ALLOWED : ArrowPickup.DISALLOWED);
    EntityDamageByEntityEvent hit = adapt.post(new EntityDamageByEntityEvent(player, arrow, arrow, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 6D, false, FinalDamage.IDENTITY));
    platform.scheduler().advance(2);
    return hit;
  }

  private double xp() {
    profile.getData().getSkillLine("taming").flushXpPool(null);
    return profile.getData().getSkillLine("taming").getXp();
  }
}
