package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Discovery, second ability: Foresight lengthens the parry window against studied species. */
class ForesightTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final Id SKELETON = Id.minecraft("skeleton");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "discovery", SkillDiscovery.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aRaise700MillisecondsEarlyParriesAStudiedZombieAtTheTopLevel() throws InterruptedException {
    learn(3);
    study(ZOMBIE, 50D);

    assertThat(shield.unblocked(shield.zombie(0.5D, 2.5D), 700L).isCancelled()).isTrue();
  }

  @Test
  void anUnstudiedHuskKeepsThePlainWindow() throws InterruptedException {
    learn(3);
    study(ZOMBIE, 50D);
    FakeLiving husk = shield.bench.world.add(new FakeLiving(Id.minecraft("husk"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y, 2.5D)));

    assertThat(shield.unblocked(husk, 700L).isCancelled()).isFalse();
  }

  @Test
  void notesBelowTheCapGiveHalfTheLongerWindow() throws InterruptedException {
    learn(3);
    study(ZOMBIE, 0.05D);

    assertThat(shield.unblocked(shield.zombie(0.5D, 2.5D), 750L).isCancelled()).isFalse();
    assertThat(shield.unblocked(shield.zombie(1.5D, 2.5D), 450L).isCancelled()).isTrue();
  }

  @Test
  void theFirstLevelWindowIsShorter() throws InterruptedException {
    learn(1);
    study(ZOMBIE, 50D);

    assertThat(shield.unblocked(shield.zombie(0.5D, 2.5D), 700L).isCancelled()).isFalse();
    assertThat(shield.unblocked(shield.zombie(1.5D, 2.5D), 450L).isCancelled()).isTrue();
  }

  @Test
  void aParriedSkeletonArrowFliesBackAtTheShooter() {
    learn(3);
    study(SKELETON, 50D);
    FakeLiving skeleton = shield.bench.world.add(new FakeLiving(SKELETON,
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y, 8D)));
    FakeProjectile arrow = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    arrow.setShooter(skeleton);
    arrow.setVelocity(new Vec3(0D, 0D, -1D));
    shield.shield();
    shield.raise();
    shield.bench.player.setBlocking(true);

    shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, arrow, skeleton, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, base -> base));
    shield.bench.advance(2);

    assertThat(arrow.shooter()).isSameAs(shield.bench.player);
    assertThat(arrow.velocity().z()).isPositive();
  }

  @Test
  void anUnstudiedArchersArrowIsNotSentBack() {
    learn(3);
    FakeLiving skeleton = shield.bench.world.add(new FakeLiving(SKELETON,
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y, 8D)));
    FakeProjectile arrow = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    arrow.setShooter(skeleton);
    arrow.setVelocity(new Vec3(0D, 0D, -1D));
    shield.shield();
    shield.raise();
    shield.bench.player.setBlocking(true);

    shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, arrow, skeleton, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, base -> base));
    shield.bench.advance(2);

    assertThat(arrow.shooter()).isSameAs(skeleton);
  }

  @Test
  void aSecondHitAfterAParryNeedsAFreshRaise() throws InterruptedException {
    learn(3);
    study(ZOMBIE, 50D);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    assertThat(shield.unblocked(zombie, 100L).isCancelled()).isTrue();
    assertThat(shield.struck(zombie, 6D).isCancelled()).isFalse();
  }

  @Test
  void aPlayerGetsThePlainWindow() throws InterruptedException {
    learn(3);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    assertThat(shield.unblocked(rival, 500L).isCancelled()).isFalse();
  }

  @Test
  void weakPointOpensOnAWidenedParry() throws InterruptedException {
    learn(3);
    shield.bench.kit.learn("blocking", "discovery", AbilitySlot.FIRST, 3);
    study(ZOMBIE, 50D);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    shield.unblocked(zombie, 700L);
    FakePlayer p = shield.bench.player;
    EntityDamageByEntityEvent swing = BridgedPost.post(shield.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(
        zombie, p, p, DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 10D, false, FinalDamage.IDENTITY));

    assertThat(swing.damage()).isGreaterThan(10D);
  }

  private void learn(int level) {
    shield.ability(AbilitySlot.SECOND, level, Foresight.class);
    ExplorersLuck luck = SkillHost.of(shield.bench.registry.getSkill("discovery")).getUpgrades().stream()
        .filter(ExplorersLuck.class::isInstance).map(ExplorersLuck.class::cast).findFirst().orElseThrow();
    shield.bench.profile.getData().getSkillLine("discovery").setAdaptation(luck, 1);
  }

  private void study(Id species, double bank) {
    SpeciesNotes.record(profile(), species, bank, bank);
  }

  private PlayerProfile profile() {
    return shield.bench.handler("blocking", "discovery", AbilitySlot.SECOND, Foresight.class).getPlayer(shield.bench.player);
  }
}
