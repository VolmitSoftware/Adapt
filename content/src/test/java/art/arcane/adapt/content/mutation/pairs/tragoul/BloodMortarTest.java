package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** TragOul leading Golemancy, first ability: Blood Mortar mends your hurt golem with siphon healing you cannot use. */
class BloodMortarTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<GolemancyRuntime> runtime;
  private OverflowHealMob golem;
  private CrimsonTide tide;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillGolemancy.class));
    tide = OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    golem = OverflowHealMob.animal(bench.platform, Id.minecraft("iron_golem"), 4D, 4D);
    golem.setHealth(5D);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(bench.player.uuid());
    when(handle.entity()).thenReturn(golem);
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loaded()).thenReturn(List.of(handle));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  @AfterEach
  void stop() {
    runtime.close();
    bench.close();
  }

  @Test
  void spareSiphonHealingMendsTheGolemTwiceOverAtTheFirstLevel() {
    bench.ability("tragoul", "golemancy", AbilitySlot.FIRST, 1);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    assertThat(bench.handler("tragoul", "golemancy", AbilitySlot.FIRST, BloodMortar.class)).isNotNull();

    double heal = siphoned(OverflowHealBench.credited(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 4D));

    assertThat(golem.health()).isCloseTo(5D + (heal * 2D), within(1.0E-9D));
  }

  @Test
  void theTopLevelMendsFourfold() {
    bench.ability("tragoul", "golemancy", AbilitySlot.FIRST, 3);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);

    double heal = siphoned(OverflowHealBench.credited(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 4D));

    assertThat(golem.health()).isCloseTo(5D + (heal * 4D), within(1.0E-9D));
  }

  @Test
  void aGolemOutOfReachIsLeftAlone() {
    bench.ability("tragoul", "golemancy", AbilitySlot.FIRST, 1);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    golem.teleport(new Loc(bench.world, 30D, SignatureBench.Y, 30D), TeleportCause.PLUGIN);

    OverflowHealBench.credited(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 4D);

    assertThat(golem.health()).isEqualTo(5D);
  }

  private double siphoned(EntityDamageByEntityEvent hit) {
    return Math.min(hit.finalDamage() * tide.getHealPercent(3), tide.getHealCapPerSecond(3));
  }
}
