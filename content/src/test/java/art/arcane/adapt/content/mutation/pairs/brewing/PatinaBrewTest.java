package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Brewing leading Golemancy, third ability: Patina Brew steps a copper golem's patina and holds it. */
class PatinaBrewTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<GolemancyRuntime> runtime;
  private final List<GolemHandle> golems = new ArrayList<>();
  private GolemRegistry registry;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillGolemancy.class));
    BrewTestKit.registries(bench.platform);
    registry = mock(GolemRegistry.class);
    when(registry.loadedOf(bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  @AfterEach
  void stop() {
    runtime.close();
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private MobRef golem(GolemBody kind, double x) {
    MobRef body = mock(MobRef.class);
    when(body.uuid()).thenReturn(UUID.randomUUID());
    when(body.isValid()).thenReturn(true);
    when(body.location()).thenReturn(new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(bench.player.uuid());
    when(handle.entity()).thenReturn(body);
    when(handle.body()).thenReturn(kind);
    when(registry.handle(body)).thenReturn(Optional.of(handle));
    golems.add(handle);
    return body;
  }

  @Test
  void bottledDecayAgesACopperGolemOneStageAndWaxesItForTheHold() {
    bench.ability("brewing", "golemancy", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "golemancy", AbilitySlot.THIRD, PatinaBrew.class);
    MobRef golem = golem(GolemBody.COPPER, 2.5D);
    when(golem.weatheringStage()).thenReturn(1);

    BrewTestKit.splash(bench, decay(), golem.location(), golem);

    verify(golem).setWeathering(2, true);
  }

  @Test
  void bottledHasteScrapesItBackAndTheHoldEnds() {
    bench.ability("brewing", "golemancy", AbilitySlot.THIRD, 1);
    MobRef golem = golem(GolemBody.COPPER, 2.5D);
    when(golem.weatheringStage()).thenReturn(2);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH,
        EffectInstance.of(BrewTestKit.HASTE, 1200, 0)), golem.location(), golem);
    verify(golem).setWeathering(1, true);
    when(golem.weatheringStage()).thenReturn(1);
    bench.advance(12_001);

    verify(golem).setWeathering(1, false);
  }

  @Test
  void anIronGolemHasNoPatina() {
    bench.ability("brewing", "golemancy", AbilitySlot.THIRD, 3);
    MobRef golem = golem(GolemBody.IRON, 2.5D);

    BrewTestKit.splash(bench, decay(), golem.location(), golem);

    verify(golem, never()).setWeathering(anyInt(), anyBoolean());
  }

  private ItemRef decay() {
    return BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(BrewTestKit.WITHER, 320, 0));
  }
}
