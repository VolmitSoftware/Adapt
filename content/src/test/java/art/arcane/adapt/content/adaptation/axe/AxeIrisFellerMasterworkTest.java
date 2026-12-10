package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.internal.LevelGate;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.engine.adaptation.AdaptationHost;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.integration.IrisTreeFellerPort;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.RuntimeSpy;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestContent;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A masterworked Iris Feller run pays the same hunger per log and keeps the food reserve; the masterwork only swaps the
 * activation cooldown for its own. Iris is the mocked tree-felling port, as in {@link AxeIrisFellerTest}.
 */
class AxeIrisFellerMasterworkTest {
  @TempDir
  Path dataDirectory;

  private IrisTreeFellerPort iris;
  private TestAdapt adapt;

  @BeforeEach
  void installIris() {
    adapt = TestAdapt.start(TestPlatform.builder(dataDirectory).build(), List.of());
    iris = mock(IrisTreeFellerPort.class);
    AdaptPorts.install(IrisTreeFellerPort.class, iris);
  }

  @AfterEach
  void uninstallIris() {
    AdaptPorts.uninstall(IrisTreeFellerPort.class);
    adapt.close();
  }

  @Test
  void aMasterworkedRunPaysTheConfiguredHungerPerLog() {
    AxeIrisFeller.Config config = new AxeIrisFeller.Config();
    AxeIrisFeller adaptation = create(config, true);
    Fixture fixture = fixture(20);
    AtomicReference<IrisTreeFellerPort.RunHooks> hooks = acceptRuns(fixture);

    adaptation.on(fixture.event());
    hooks.get().onActivationAccepted();

    assertThat(hooks.get().reserveLogCost()).isTrue();
    hooks.get().commitLogCost();
    assertThat(fixture.food()).hasValue(20 - config.hungerCost);
  }

  @Test
  void aMasterworkedRunStillNeedsTheFoodForItsFirstLog() {
    AxeIrisFeller adaptation = create(new AxeIrisFeller.Config(), true);
    Fixture fixture = fixture(1);
    stubTree(fixture);

    adaptation.on(fixture.event());

    verify(iris, times(0)).tryFell(same(fixture.event()), eq(0), any(IrisTreeFellerPort.RunHooks.class));
  }

  @Test
  void aMasterworkedFellerUsesTheMasterworkCooldown() {
    AxeIrisFeller.Config config = new AxeIrisFeller.Config();
    config.cooldownSeconds = 30;
    config.masterworkCooldownSeconds = 0;
    AxeIrisFeller masterworked = create(config, true);
    Fixture fixture = fixture(20);
    AtomicReference<IrisTreeFellerPort.RunHooks> hooks = acceptRuns(fixture);

    masterworked.on(fixture.event());
    hooks.get().onActivationAccepted();
    masterworked.on(fixture.event());

    verify(iris, times(2)).tryFell(same(fixture.event()), eq(0), any(IrisTreeFellerPort.RunHooks.class));
  }

  @Test
  void anUnmasterworkedFellerKeepsTheNormalCooldown() {
    AxeIrisFeller.Config config = new AxeIrisFeller.Config();
    config.cooldownSeconds = 30;
    config.masterworkCooldownSeconds = 0;
    AxeIrisFeller plain = create(config, false);
    Fixture fixture = fixture(20);
    AtomicReference<IrisTreeFellerPort.RunHooks> hooks = acceptRuns(fixture);

    plain.on(fixture.event());
    hooks.get().onActivationAccepted();
    plain.on(fixture.event());

    verify(iris, times(1)).tryFell(same(fixture.event()), eq(0), any(IrisTreeFellerPort.RunHooks.class));
  }

  @Test
  void theMasterworkCooldownDefaultsToFifteenSecondsAndNormalizesToZeroOrMore() {
    AxeIrisFeller.Config config = new AxeIrisFeller.Config();
    assertThat(config.masterworkCooldownSeconds).isEqualTo(15);

    config.masterworkCooldownSeconds = -5;
    TestContent.adaptation(Id.adapt("axes"), AxeIrisFeller::new).normalizeLoadedConfig(config);

    assertThat(config.masterworkCooldownSeconds).isZero();
  }

  private AtomicReference<IrisTreeFellerPort.RunHooks> acceptRuns(Fixture fixture) {
    AtomicReference<IrisTreeFellerPort.RunHooks> hooks = new AtomicReference<>();
    stubTree(fixture);
    when(iris.tryFell(same(fixture.event()), eq(0), any(IrisTreeFellerPort.RunHooks.class))).thenAnswer(invocation -> {
      hooks.set(invocation.getArgument(2));
      return true;
    });
    return hooks;
  }

  private void stubTree(Fixture fixture) {
    when(iris.isManagedBreak(fixture.event())).thenReturn(false);
    when(iris.isTreeBlock(fixture.block())).thenReturn(true);
  }

  private static AxeIrisFeller create(AxeIrisFeller.Config config, boolean masterworked) {
    AxeIrisFeller adaptation = TestContent.adaptation(Id.adapt("axes"), AxeIrisFeller::new);
    ComponentHost.of(adaptation).useFixedConfig(config);
    AdaptationHost runtime = RuntimeSpy.install(adaptation, adaptation);
    doReturn(1).when(runtime).activeLevel(any(), any(LevelGate.class), any(), any(), any(), anyBoolean());
    doReturn(masterworked).when(runtime).masterworked(any());
    doAnswer(call -> {
      PlayerPreference<?> preference = call.getArgument(1);
      if (preference == AxePreferences.RESERVE) {
        return AxePreferences.RESERVE.parse(AxePreferences.Reserve.NONE.name()).orElseThrow();
      }
      return preference.defaultValue();
    }).when(runtime).preference(any(), any());
    return adaptation;
  }

  private static Fixture fixture(int foodLevel) {
    BlockBreakEvent event = mock(BlockBreakEvent.class);
    BlockRef block = mock(BlockRef.class);
    WorldRef world = mock(WorldRef.class);
    when(world.uid()).thenReturn(UUID.randomUUID());
    Loc location = new Loc(world, 0, 64, 0);
    PlayerRef player = mock(PlayerRef.class);
    PlayerInventoryRef inventory = mock(PlayerInventoryRef.class);
    ItemRef axe = mock(ItemRef.class);
    when(event.block()).thenReturn(block);
    when(block.world()).thenReturn(world);
    when(event.player()).thenReturn(player);
    when(block.location()).thenReturn(location);
    when(player.uuid()).thenReturn(UUID.randomUUID());
    when(player.inventory()).thenReturn(inventory);
    when(player.isSneaking()).thenReturn(true);
    AtomicInteger food = new AtomicInteger(foodLevel);
    when(player.foodLevel()).thenAnswer(invocation -> food.get());
    doAnswer(invocation -> {
      food.set(invocation.getArgument(0));
      return null;
    }).when(player).setFoodLevel(anyInt());
    when(inventory.mainHand()).thenReturn(axe);
    when(axe.type()).thenReturn(Id.minecraft("iron_axe"));
    return new Fixture(event, block, food);
  }

  private record Fixture(BlockBreakEvent event, BlockRef block, AtomicInteger food) {
  }
}
