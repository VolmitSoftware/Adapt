package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.engine.fx.ViewerGlowPort;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.nio.file.Path;

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** Seaborne leading Discovery, first ability: Sonar Trident outlines creatures and containers around a throw's impact. */
class SonarTridentTest {
  private static final int WALL_X = 6;
  /** The cell in front of the wall face the trident strikes, where the impact is. */
  private static final double IMPACT_X = WALL_X - 0.5D;

  @TempDir
  Path data;

  private ViewerHost viewers;
  private ViewerDisplayPort displays;
  private SeaBench sea;

  @BeforeEach
  void start() {
    viewers = mock(ViewerHost.class);
    displays = mock(ViewerDisplayPort.class);
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    sea = new SeaBench(TestPlatform.builder(data).viewers(viewers).build(), SkillDiscovery.class, "discovery");
    sea.bench.world.set(WALL_X, Y, 0, "stone");
  }

  @AfterEach
  void stop() {
    ViewerGlowPort.current().discardViewer(sea.bench.player.uuid());
    sea.close();
    AdaptPorts.uninstall(ViewerDisplayPort.class);
  }

  private SonarTrident learn(int level) {
    return sea.ability(AbilitySlot.FIRST, level, SonarTrident.class);
  }

  private ProjectileHitEvent hitWall() {
    return sea.bench.adapt.post(new ProjectileHitEvent(sea.throwTrident(), null, sea.bench.world.blockAt(WALL_X, Y, 0),
        BlockFace.WEST));
  }

  private FakeLiving cow(double x, double z) {
    return sea.bench.world.add(new FakeLiving(Id.minecraft("cow"), new Loc(sea.bench.world, x, Y, z)));
  }

  private FakePlayer other(String name, double x, double z) {
    return sea.bench.platform.player(name, x, Y, z);
  }

  private void glowed(FakeLiving mob) {
    verify(viewers).setGlow(eq(sea.bench.player), eq(mob), any(GlowColor.class));
  }

  @Test
  void creaturesAroundTheImpactGlowForTheThrowerAlone() {
    learn(1);
    FakeLiving zombie = sea.zombie(8D);
    FakeLiving behindRock = cow(IMPACT_X + 9D, 9D);
    FakePlayer bystander = other("Bystander", 30D, 30D);

    hitWall();

    glowed(zombie);
    glowed(behindRock);
    verify(viewers, never()).setGlow(eq(bystander), any(), any(GlowColor.class));
    verify(viewers, never()).setGlow(eq(sea.bench.player), eq(sea.bench.player), any(GlowColor.class));
  }

  @Test
  void hostileAndPassiveCreaturesGetDifferentColours() {
    learn(1);
    FakeLiving zombie = sea.monster(8D);
    FakeLiving cow = cow(IMPACT_X + 1D, 3D);

    hitWall();

    ArgumentCaptor<GlowColor> hostile = ArgumentCaptor.forClass(GlowColor.class);
    ArgumentCaptor<GlowColor> passive = ArgumentCaptor.forClass(GlowColor.class);
    verify(viewers).setGlow(eq(sea.bench.player), eq(zombie), hostile.capture());
    verify(viewers).setGlow(eq(sea.bench.player), eq(cow), passive.capture());
    assertThat(hostile.getValue()).isNotEqualTo(passive.getValue());
  }

  @Test
  void aCreatureBeyondTheFirstLevelRadiusStaysDark() {
    learn(1);
    FakeLiving far = cow(IMPACT_X + 19D, 0.5D);

    hitWall();

    verify(viewers, never()).setGlow(eq(sea.bench.player), eq(far), any(GlowColor.class));
  }

  @Test
  void theSecondLevelReachesFartherThanTheFirst() {
    learn(2);
    FakeLiving far = cow(IMPACT_X + 19D, 0.5D);

    hitWall();

    glowed(far);
  }

  @Test
  void aPlayerBehindAWallFarFromTheImpactIsNotRevealed() {
    learn(3);
    for (int z = -3; z <= 3; z++) {
      for (int y = Y - 2; y <= Y + 3; y++) {
        sea.bench.world.set(14, y, z, "stone");
      }
    }
    FakePlayer behind = other("Behind", IMPACT_X + 15D, 0.5D);

    hitWall();

    verify(viewers, never()).setGlow(eq(sea.bench.player), eq(behind), any(GlowColor.class));
  }

  @Test
  void aPlayerInPlainViewNextToTheImpactIsRevealedButOneBehindAWallIsNot() {
    learn(1);
    FakePlayer near = other("Near", IMPACT_X - 3D, 0.5D);
    FakePlayer hidden = other("Hidden", IMPACT_X, 4.5D);
    for (int x = 3; x <= 7; x++) {
      for (int y = Y; y <= Y + 2; y++) {
        sea.bench.world.set(x, y, 2, "stone");
      }
    }

    hitWall();

    verify(viewers).setGlow(eq(sea.bench.player), eq(near), any(GlowColor.class));
    verify(viewers, never()).setGlow(eq(sea.bench.player), eq(hidden), any(GlowColor.class));
  }

  @Test
  void theCreatureTheTridentHitIsRevealedEvenWhenItIsAPlayer() {
    learn(1);
    FakePlayer struck = other("Struck", IMPACT_X, 0.5D);

    FakeProjectile trident = sea.throwTrident();
    sea.bench.adapt.post(new ProjectileHitEvent(trident, struck, null, null));

    verify(viewers).setGlow(eq(sea.bench.player), eq(struck), any(GlowColor.class));
  }

  @Test
  void anInvisiblePlayerIsNeverRevealed() {
    learn(1);
    FakePlayer struck = other("Ghost", IMPACT_X, 0.5D);
    struck.setInvisible(true);

    sea.bench.adapt.post(new ProjectileHitEvent(sea.throwTrident(), struck, null, null));

    verify(viewers, never()).setGlow(eq(sea.bench.player), eq(struck), any(GlowColor.class));
  }

  @Test
  void chestsAndSpawnersInRadiusShowKeenEyesOutline() {
    learn(1);
    sea.bench.world.set(9, Y, 4, "chest");
    sea.bench.world.set(10, Y - 3, 2, "spawner");
    sea.bench.world.set(40, Y, 2, "chest");

    hitWall();

    ArgumentCaptor<Rgb> colours = ArgumentCaptor.forClass(Rgb.class);
    verify(displays, times(2)).showBlock(anyString(), anyString(), eq(sea.bench.player), any(Loc.class),
        any(BlockStateRef.class), colours.capture(), anyInt());
    assertThat(colours.getAllValues()).hasSize(2).doesNotHaveDuplicates();
  }

  @Test
  void theCooldownFollowsTheLevelAndBlocksTheNextThrow() {
    SonarTrident ability = learn(1);
    FakeLiving zombie = sea.zombie(8D);

    assertThat(ability.cooldownMillis(1)).isEqualTo(10_000L);
    assertThat(ability.cooldownMillis(2)).isEqualTo(8_000L);
    assertThat(ability.cooldownMillis(3)).isEqualTo(6_000L);
    hitWall();
    assertThat(sea.bench.ready(ability)).isFalse();
    hitWall();

    verify(viewers, times(1)).setGlow(eq(sea.bench.player), eq(zombie), any(GlowColor.class));
  }

  @Test
  void aThrowThatFindsNothingKeepsTheAbilityReady() {
    SonarTrident ability = learn(1);

    hitWall();

    assertThat(sea.bench.ready(ability)).isTrue();
  }

  @Test
  void withoutTheAbilityNothingGlows() {
    sea.mutateOnly();
    sea.zombie(8D);

    hitWall();

    verify(viewers, never()).setGlow(any(), any(), any(GlowColor.class));
  }
}
