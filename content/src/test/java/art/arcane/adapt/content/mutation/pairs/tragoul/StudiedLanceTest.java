package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryInsight;
import art.arcane.adapt.content.adaptation.discovery.InsightLens;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** TragOul leading Discovery, second ability: Studied Lance goes first for the creature you looked over. */
class StudiedLanceTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<Mutations> parents;
  private MockedStatic<InsightLens> lens;
  private FakeLiving near;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillDiscovery.class));
    parents = LanceTestKit.parents(Map.of(TragoulLance.ID, 1, DiscoveryInsight.ID, 1));
    lens = mockStatic(InsightLens.class, CALLS_REAL_METHODS);
    near = MutationKit.zombie(bench.world, 5.5D, SignatureBench.Y, 0.5D);
  }

  @AfterEach
  void stop() {
    lens.close();
    parents.close();
    bench.close();
  }

  @Test
  void theLanceGoesForTheStudiedCreatureOverTheNearestOne() {
    bench.ability("tragoul", "discovery", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "discovery", AbilitySlot.SECOND, StudiedLance.class)).isNotNull();
    FakeLiving studied = study(13.5D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 2D);

    assertThat(studied.damageTaken()).isPositive();
    assertThat(near.damageTaken()).isZero();
  }

  @Test
  void aStudiedCreatureOutOfReachIsPassedOver() {
    bench.ability("tragoul", "discovery", AbilitySlot.SECOND, 1);
    FakeLiving studied = study(20.5D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 2D);

    assertThat(studied.damageTaken()).isZero();
    assertThat(near.damageTaken()).isPositive();
  }

  @Test
  void theTopLevelReachesTwentyBlocks() {
    bench.ability("tragoul", "discovery", AbilitySlot.SECOND, 3);
    FakeLiving studied = study(20.5D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 2D);

    assertThat(studied.damageTaken()).isPositive();
  }

  private FakeLiving study(double x) {
    FakeLiving studied = MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D);
    studied.setHealth(100D);
    bench.platform.host().track(studied);
    lens.when(() -> InsightLens.lookTarget(any(PlayerRef.class), any(Loc.class), anyDouble()))
        .thenReturn((LivingRef) studied);
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at.add(0.2D, 0D, 0D)));
    return studied;
  }
}
