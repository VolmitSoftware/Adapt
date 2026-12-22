package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.discovery.InsightReads;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Discovery leading Axes, third ability: Seeking Throw steers the axe to a read mob and refills on studied kills. */
class SeekingThrowTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final Id IRON_AXE = Id.minecraft("iron_axe");
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final long HOLD = 500L;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theThrowCurvesTowardAReadMobWithinTheTurnLimit() {
    SeekingThrow seeking = learn(1);
    FakeLiving aside = zombie(10.5D, 6.5D);
    read(aside);
    List<AdaptEffectEvent> trails = DiscoveryBench.cues(bench, "seeking_throw");

    ProjectileRef axe = throwAxe();
    Vec3 start = axe.velocity();
    Vec3 toward = aside.location().position().add(0D, aside.height() * 0.5D, 0D).subtract(axe.location().position());
    double before = angle(start, toward);
    bench.advance(1);

    assertThat(angle(axe.velocity(), toward)).isLessThan(before);
    assertThat(angle(start, axe.velocity())).isLessThanOrEqualTo(3.0001D);
    assertThat(trails).hasSize(1);

    bench.advance(seeking.seekTicks(1) + 10);

    assertThat(angle(start, axe.velocity())).isCloseTo(30D, within(0.01D));
  }

  @Test
  void theTurnGrowsWithTheLevel() {
    SeekingThrow seeking = learn(1);

    assertThat(seeking.seekTicks(1) * 3D).isEqualTo(30D);
    assertThat(seeking.seekTicks(2) * 3D).isEqualTo(45D);
    assertThat(seeking.seekTicks(3) * 3D).isEqualTo(60D);
    assertThat(seeking.range(3)).isGreaterThan(seeking.range(1));
  }

  @Test
  void withoutAReadTheThrowFliesStraight() {
    learn(1);
    zombie(10.5D, 6.5D);

    ProjectileRef axe = throwAxe();
    Vec3 start = axe.velocity();
    bench.advance(5);

    assertThat(angle(start, axe.velocity())).isLessThan(1.0E-6D);
  }

  @Test
  void aReadPlayerIsNeverSought() {
    learn(3);
    FakePlayer rival = bench.platform.player("Rival", 10.5D, SignatureBench.Y, 6.5D);
    read(rival);

    ProjectileRef axe = throwAxe();
    Vec3 start = axe.velocity();
    bench.advance(5);

    assertThat(angle(start, axe.velocity())).isLessThan(1.0E-6D);
  }

  @Test
  void killingAStudiedSpeciesClearsTheThrowCooldown() {
    learn(1);
    study();
    FakeLiving struck = zombie(0.5D, 6.5D);
    struck.setHealth(1D);

    land(throwAxe(), struck);

    assertThat(bench.player.cooldownTicks(IRON_AXE)).isZero();
  }

  @Test
  void killingAnUnstudiedSpeciesKeepsTheCooldown() {
    learn(1);
    FakeLiving struck = zombie(0.5D, 6.5D);
    struck.setHealth(1D);

    land(throwAxe(), struck);

    assertThat(bench.player.cooldownTicks(IRON_AXE)).isPositive();
  }

  @Test
  void killingASpawnerMobKeepsTheCooldown() {
    learn(1);
    study();
    FakeLiving struck = zombie(0.5D, 6.5D);
    struck.setHealth(1D);
    MobOrigin.record(struck, CreatureSpawnEvent.Reason.SPAWNER);

    land(throwAxe(), struck);

    assertThat(bench.player.cooldownTicks(IRON_AXE)).isPositive();
  }

  @Test
  void atLevelThreeTheReturnStrikesTwoStudiedCreaturesBesideItsPath() {
    learn(3);
    study();
    List<FakeLiving> beside = List.of(zombie(3.0D, 4.0D), zombie(3.0D, 6.0D), zombie(3.0D, 8.0D));

    landOnGround(throwAxe());

    assertThat(beside.stream().filter((FakeLiving zombie) -> zombie.damageTaken() > 0D).count()).isEqualTo(2L);
  }

  @Test
  void belowLevelThreeTheReturnKeepsToItsPath() {
    learn(2);
    study();
    List<FakeLiving> beside = List.of(zombie(3.0D, 4.0D), zombie(3.0D, 6.0D), zombie(3.0D, 8.0D));

    landOnGround(throwAxe());

    assertThat(beside.stream().filter((FakeLiving zombie) -> zombie.damageTaken() > 0D).count()).isZero();
  }

  private SeekingThrow learn(int level) {
    bench.ability("discovery", "axes", AbilitySlot.THIRD, level);
    bench.upgrade("axes", Worldsplitter.class, 1);
    return bench.handler("discovery", "axes", AbilitySlot.THIRD, SeekingThrow.class);
  }

  private void study() {
    bench.upgrade("discovery", ExplorersLuck.class, 1);
    SpeciesNotes.record(PlayerApi.profile(bench.profile), ZOMBIE, 0.1D, 1000D);
  }

  /** An Insight read of {@code target} that just finished. */
  private void read(LivingRef target) {
    long now = AdaptApi.clock().millis();
    InsightReads.observe(bench.player, target, now - HOLD, HOLD);
    InsightReads.observe(bench.player, target, now, HOLD);
  }

  private FakeLiving zombie(double x, double z) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
  }

  private ProjectileRef throwAxe() {
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef projectile && SNOWBALL.equals(projectile.type())) {
        return projectile;
      }
    }
    throw new AssertionError("No axe was thrown");
  }

  private void land(ProjectileRef axe, FakeLiving struck) {
    axe.teleport(struck.location(), TeleportCause.PLUGIN);
    bench.adapt.post(new ProjectileHitEvent(axe, struck, null, null));
    bench.advance(6);
  }

  private void landOnGround(ProjectileRef axe) {
    axe.teleport(new Loc(bench.world, 0.5D, SignatureBench.Y, 12.5D), TeleportCause.PLUGIN);
    bench.adapt.post(new ProjectileHitEvent(axe, null, bench.world.blockAt(0, SignatureBench.Y - 1, 12), BlockFace.UP));
    bench.advance(6);
  }

  private static double angle(Vec3 a, Vec3 b) {
    return Math.toDegrees(Math.acos(Math.max(-1D, Math.min(1D, a.normalize().dot(b.normalize())))));
  }
}
