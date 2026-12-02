package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

import static org.assertj.core.api.Assertions.assertThat;

/** Guardian Instinct pays for shots a pet takes from a real attacker, never for the owner's own arrows; only uncollectable shots become bolts. */
class TamingGuardianInstinctTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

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
    FakeLiving wolf = platform.world().add(new FakeLiving(Id.minecraft("wolf"), new Loc(platform.world(), 2.5D, 61D, 0.5D)));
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
