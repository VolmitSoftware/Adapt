package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.fx.ViewerGlowPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.EntityCombustByEntityEvent;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Nether leading Hunter, second ability: Firebrand Quarry marks what your fire lights. */
class FirebrandQuarryTest {
  private static final double HIT = 4D;

  @TempDir
  Path data;

  private NetherBench nether;
  private FakePlayer player;
  private FakeLiving zombie;
  private final ViewerGlowPort glow = mock(ViewerGlowPort.class);

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillHunter.class, "hunter");
    NetherBench.disable(art.arcane.adapt.platform.value.Id.adapt("nether/magma_skin"));
    player = nether.bench.player;
    zombie = nether.zombie(2.5D, 0.5D);
    when(glow.isAvailable()).thenReturn(true);
    AdaptPorts.install(ViewerGlowPort.class, glow);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ViewerGlowPort.class);
    nether.close();
  }

  @Test
  void aCreatureYourFireAspectLightsTakesMoreFromYourHits() {
    nether.learn(AbilitySlot.SECOND, 1, FirebrandQuarry.class);

    ignite(zombie);

    assertThat(hit(zombie)).isCloseTo(HIT * 1.15D, within(1.0E-9D));
  }

  @Test
  void aCreatureYouDidNotLightTakesNormalDamage() {
    nether.learn(AbilitySlot.SECOND, 1, FirebrandQuarry.class);

    assertThat(hit(zombie)).isEqualTo(HIT);
  }

  @Test
  void searFromYourNetherFireMarksTheCreatureOnTheNextSweep() {
    FirebrandQuarry ability = nether.learn(AbilitySlot.SECOND, 1, FirebrandQuarry.class);
    NetherBurn.sear(ability, zombie, 1D, 100, player);

    ability.onTick();
    nether.bench.advance(2);

    assertThat(hit(zombie)).isCloseTo(HIT * 1.15D, within(1.0E-9D));
    verify(glow).setFor(any(), eq(zombie), eq(player), any(Rgb.class), anyInt());
  }

  @Test
  void theBonusRisesWithTheLevel() {
    nether.learn(AbilitySlot.SECOND, 3, FirebrandQuarry.class);

    ignite(zombie);

    assertThat(hit(zombie)).isCloseTo(HIT * 1.35D, within(1.0E-9D));
  }

  @Test
  void onlyYouSeeTheOutline() {
    nether.learn(AbilitySlot.SECOND, 1, FirebrandQuarry.class);
    FakePlayer other = nether.bench.platform.player("Other", 5D, SignatureBench.Y, 0.5D);

    ignite(zombie);

    verify(glow).setFor(any(), eq(zombie), eq(player), any(Rgb.class), anyInt());
    verify(glow, never()).setFor(any(), any(), eq(other), any(Rgb.class), anyInt());
  }

  @Test
  void aPlayerGetsTheCappedBonusAndNoOutline() {
    nether.learn(AbilitySlot.SECOND, 3, FirebrandQuarry.class);
    FakePlayer rival = nether.bench.platform.player("Rival", 2.5D, SignatureBench.Y, 2.5D);

    ignite(rival);

    assertThat(nether.bench.kit.hit(player, rival, HIT, false).damage()).isCloseTo(HIT * 1.1D, within(1.0E-9D));
    verify(glow, never()).setFor(any(), eq((EntityRef) rival), any(), any(Rgb.class), anyInt());
  }

  @Test
  void theMarkExpires() {
    FirebrandQuarry ability = nether.learn(AbilitySlot.SECOND, 1, FirebrandQuarry.class);
    ability.getConfig().markMillisByLevel = new long[]{-1L, -1L, -1L};

    ignite(zombie);

    assertThat(hit(zombie)).isEqualTo(HIT);
  }

  @Test
  void anotherPlayersFireDoesNotMarkForYou() {
    nether.learn(AbilitySlot.SECOND, 1, FirebrandQuarry.class);
    FakePlayer other = nether.bench.platform.player("Other", 5D, SignatureBench.Y, 0.5D);

    nether.bench.adapt.post(new EntityCombustByEntityEvent(zombie, other, 80));

    assertThat(hit(zombie)).isEqualTo(HIT);
  }

  @Test
  void waterThatPutsTheFireOutDoesNotEndTheBurnOnAMarkedMob() {
    nether.learn(AbilitySlot.SECOND, 1, FirebrandQuarry.class);
    zombie.setFireTicks(100);
    ignite(zombie);
    nether.bench.advance(6);

    zombie.setInWater(true);
    zombie.setFireTicks(0);
    nether.bench.advance(12);

    assertThat(NetherBurn.state(zombie)).isNotNull();
  }

  @Test
  void aHitOnAMarkedBurningMobRestartsItsFire() {
    nether.learn(AbilitySlot.SECOND, 1, FirebrandQuarry.class);
    zombie.setFireTicks(100);
    ignite(zombie);
    zombie.setFireTicks(10);

    hit(zombie);

    assertThat(zombie.fireTicks()).isGreaterThanOrEqualTo(60);
  }

  private void ignite(FakeLiving target) {
    target.setFireTicks(Math.max(target.fireTicks(), 80));
    nether.bench.adapt.post(new EntityCombustByEntityEvent(target, player, 80));
  }

  private double hit(FakeLiving target) {
    return nether.bench.kit.hit(player, target, HIT, false).damage();
  }
}
