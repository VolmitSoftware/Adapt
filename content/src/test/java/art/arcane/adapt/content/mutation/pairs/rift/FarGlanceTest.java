package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.fx.ViewerGlowPort;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Rift leading Discovery, third ability: Far Glance scouts where a sneak-thrown pearl lands. */
class FarGlanceTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final int Y = SignatureBench.Y;
  private static final double LANDING = 20.5D;
  private static final double HIT = 4D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;
  private final ViewerGlowPort glow = mock(ViewerGlowPort.class);

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillDiscovery.class));
    clock = new Clock();
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    when(glow.isAvailable()).thenReturn(true);
    AdaptPorts.install(ViewerGlowPort.class, glow);
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ViewerGlowPort.class);
    bench.close();
  }

  @Test
  void aSneakThrownPearlScoutsAndTheThrowerDoesNotTeleport() {
    learn(1);
    FakeLiving near = zombie(LANDING + 3D);
    Loc start = bench.player.location();

    FakeProjectile pearl = throwPearl();
    ProjectileHitEvent hit = land(pearl);
    PlayerTeleportEvent teleport = teleportOf();

    assertThat(hit.isCancelled()).isTrue();
    assertThat(pearl.isValid()).isFalse();
    assertThat(teleport.isCancelled()).as("the pearl's teleport is called off").isTrue();
    assertThat(bench.player.location().distance(start)).isLessThan(0.5D);
    verify(glow).setFor(any(), eq(near), eq(bench.player), any(Rgb.class), anyInt());
  }

  @Test
  void theOutlineRadiusGrowsWithTheLevel() {
    learn(1);
    FakeLiving inside = zombie(LANDING + 10D);
    FakeLiving edge = zombie(LANDING + 14D);
    FakeLiving outside = zombie(LANDING + 20D);

    land(throwPearl());

    verify(glow).setFor(any(), eq(inside), eq(bench.player), any(Rgb.class), anyInt());
    verify(glow, never()).setFor(any(), eq(edge), any(), any(Rgb.class), anyInt());
    verify(glow, never()).setFor(any(), eq(outside), any(), any(Rgb.class), anyInt());
    bench.kit.learn("rift", "discovery", AbilitySlot.THIRD, 2);

    land(throwPearl());

    verify(glow).setFor(any(), eq(edge), eq(bench.player), any(Rgb.class), anyInt());
    verify(glow, never()).setFor(any(), eq(outside), any(), any(Rgb.class), anyInt());
  }

  @Test
  void aPlayerIsNeverOutlined() {
    learn(1);
    FakePlayer other = bench.platform.player("Other", LANDING + 2D, Y, 0.5D);

    land(throwPearl());

    verify(glow, never()).setFor(any(), eq(other), any(), any(Rgb.class), anyInt());
  }

  @Test
  void outlinedCreaturesTakeMoreDamageFromYouForFifteenSeconds() {
    learn(1);
    FakeLiving target = zombie(LANDING + 2D);
    FakeLiving unseen = zombie(LANDING + 40D);

    land(throwPearl());

    assertThat(hit(target)).isCloseTo(HIT * 1.15D, within(1.0E-6D));
    assertThat(hit(unseen)).isCloseTo(HIT, within(1.0E-6D));
    clock.advance(16_000L);
    assertThat(hit(target)).as("past 15 s").isCloseTo(HIT, within(1.0E-6D));
  }

  @Test
  void theDamageBonusGrowsWithTheLevel() {
    learn(3);
    FakeLiving target = zombie(LANDING + 2D);

    land(throwPearl());

    assertThat(hit(target)).isCloseTo(HIT * 1.25D, within(1.0E-6D));
  }

  @Test
  void aScoutCannotBankAStudyWithoutTheFusedUpgrade() {
    learn(1);
    zombie(LANDING + 2D);

    land(throwPearl());

    assertThat(DiscoveryFieldNotes.studied(bench.player, ZOMBIE)).isFalse();
  }

  @Test
  void eachSpeciesIsStudiedOnceInTenMinutes() {
    learn(1);
    DiscoveryFieldNotes notes = PairAbility.owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    ExplorersLuck luck = bench.upgrade("discovery", ExplorersLuck.class, 1);
    zombie(LANDING + 2D);
    assertThat(notes.hasNotes(bench.player, ZOMBIE)).isFalse();

    land(throwPearl());
    double first = luck.banked(bench.player, ZOMBIE);
    assertThat(first).isPositive();
    land(throwPearl());

    assertThat(notes.hasNotes(bench.player, ZOMBIE)).isTrue();
    assertThat(luck.banked(bench.player, ZOMBIE)).as("second glance banks nothing more").isEqualTo(first);
    clock.advance(601_000L);
    land(throwPearl());
    assertThat(luck.banked(bench.player, ZOMBIE)).isGreaterThan(first);
  }

  @Test
  void aPearlThrownStandingStillTravelsAsUsual() {
    learn(1);
    bench.player.setSneaking(false);
    zombie(LANDING + 2D);

    FakeProjectile pearl = throwPearl();
    ProjectileHitEvent hit = land(pearl);

    assertThat(hit.isCancelled()).isFalse();
    verify(glow, never()).setFor(any(), any(), any(), any(Rgb.class), anyInt());
  }

  @Test
  void aPlayerWithoutTheMutationThrowsAsUsual() {
    bench.kit.mutate("rift", "discovery");
    zombie(LANDING + 2D);

    ProjectileHitEvent hit = land(throwPearl());

    assertThat(hit.isCancelled()).isFalse();
    assertThat(hit(zombie(LANDING + 40D))).isCloseTo(HIT, within(1.0E-6D));
  }

  private FarGlance learn(int level) {
    bench.ability("rift", "discovery", AbilitySlot.THIRD, level);
    FarGlance glance = bench.handler("rift", "discovery", AbilitySlot.THIRD, FarGlance.class);
    assertThat(glance).isNotNull();
    return glance;
  }

  private FakeLiving zombie(double x) {
    return MutationKit.zombie(bench.world, x, Y, 0.5D);
  }

  private FakeProjectile throwPearl() {
    FakeProjectile pearl = new FakeProjectile(Id.minecraft("ender_pearl"), new Loc(bench.world, LANDING, Y + 0.5D, 0.5D));
    pearl.setShooter(bench.player);
    bench.world.add(pearl);
    bench.adapt.post(new ProjectileLaunchEvent(pearl));
    return pearl;
  }

  private ProjectileHitEvent land(FakeProjectile pearl) {
    return bench.adapt.post(new ProjectileHitEvent(pearl, null, bench.world.blockAt((int) LANDING, Y - 1, 0), BlockFace.UP));
  }

  private PlayerTeleportEvent teleportOf() {
    return bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(),
        new Loc(bench.world, LANDING, Y, 0.5D), TeleportCause.ENDER_PEARL));
  }

  /** Damage the player's next hit on {@code target} deals after the mutation has had its say. */
  private double hit(FakeLiving target) {
    EntityDamageByEntityEvent e = bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), HIT, false, FinalDamage.IDENTITY));
    return e.damage();
  }

  /** Wall time moves only when the test says; ticks follow the bench. */
  private final class Clock implements AdaptClock {
    private final long start = System.currentTimeMillis();
    private long offset;

    void advance(long by) {
      offset += by;
    }

    @Override
    public long millis() {
      return start + offset;
    }

    @Override
    public long tick() {
      return bench.platform.host().currentTick();
    }
  }
}
