package art.arcane.adapt.api.viewer;

import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.TestHost;
import art.arcane.adapt.api.TestStubs;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.EngineBridge;
import art.arcane.adapt.platform.AdaptPlatform;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.PlatformHost;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.fx.FxHost;
import art.arcane.adapt.platform.menu.MenuHost;
import art.arcane.adapt.platform.permission.PermissionHost;
import art.arcane.adapt.platform.protection.ProtectionHost;
import art.arcane.adapt.platform.recipe.RecipeHost;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.platform.viewer.ViewerHost;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

class ViewerGlowPortTest {
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/test"), 10);
  private static final UUID TARGET = new UUID(0L, 7L);
  private static final Rgb RED = new Rgb(255, 85, 85);

  private final List<Runnable> scheduled = new ArrayList<>();
  private EngineBridge running;

  @AfterEach
  void stop() {
    if (running != null) {
      Engine.stop(TestHost.key(), running);
    }
  }

  @Test
  void aRefreshedGlowIsNotLiftedByTheEarlierTimer() {
    start();
    Recording port = new Recording(true);

    assertThat(port.setFor(LAYER, target(), viewer(), RED, 60)).isTrue();
    assertThat(port.setFor(LAYER, target(), viewer(), RED, 60)).isTrue();
    scheduled.get(0).run();

    assertThat(port.calls).containsExactly("set RED", "set RED");

    scheduled.get(1).run();
    assertThat(port.calls).containsExactly("set RED", "set RED", "unset");
  }

  @Test
  void aGlowOnAnotherTargetKeepsItsOwnTimer() {
    start();
    Recording port = new Recording(true);
    EntityRef other = TestStubs.stub(EntityRef.class, Map.of("uuid", args -> new UUID(0L, 8L), "entityId", args -> 8));

    port.setFor(LAYER, target(), viewer(), RED, 60);
    port.setFor(LAYER, other, viewer(), RED, 60);
    scheduled.get(0).run();

    assertThat(port.calls).containsExactly("set RED", "set RED", "unset");
  }

  @Test
  void aTimedGlowThatCannotBeScheduledToEndIsLiftedAtOnce() {
    Recording port = new Recording(true);

    boolean shown = port.setFor(LAYER, target(), viewer(), RED, 40);

    assertThat(shown).isFalse();
    assertThat(port.calls).containsExactly("set RED", "unset");
  }

  @Test
  void aTimedGlowWithNoTimeSetsNothing() {
    Recording port = new Recording(true);

    assertThat(port.setFor(LAYER, target(), viewer(), RED, 0)).isFalse();
    assertThat(port.calls).isEmpty();
  }

  @Test
  void aTimedGlowOnAPortThatCannotGlowSetsNothing() {
    Recording port = new Recording(false);

    assertThat(port.setFor(LAYER, target(), viewer(), RED, 40)).isFalse();
    assertThat(port.calls).isEmpty();
  }

  private void start() {
    AdaptScheduler scheduler = TestStubs.stub(AdaptScheduler.class, Map.of(
        "runEntity", (Object[] args) -> scheduled.add((Runnable) args[1])));
    AdaptClock clock = TestStubs.stub(AdaptClock.class, Map.of());
    AdaptPlatform platform = new AdaptPlatform(stub(PlatformHost.class), scheduler, stub(FxHost.class),
        stub(ViewerHost.class), stub(MenuHost.class), stub(PermissionHost.class), stub(ProtectionHost.class),
        stub(RecipeHost.class));
    Map<String, Function<Object[], Object>> answers = Map.of(
        "platform", (Object[] args) -> platform,
        "clock", (Object[] args) -> clock);
    running = TestStubs.stub(EngineBridge.class, answers);
    Engine.start(TestHost.key(), running);
  }

  private static <T> T stub(Class<T> type) {
    return TestStubs.stub(type, Map.of());
  }

  private static EntityRef target() {
    return TestStubs.stub(EntityRef.class, Map.of("uuid", args -> TARGET, "entityId", args -> 7));
  }

  private static PlayerRef viewer() {
    return TestStubs.stub(PlayerRef.class, Map.of("uuid", args -> new UUID(0L, 1L)));
  }

  private static final class Recording implements ViewerGlowPort {
    private final boolean available;
    private final List<String> calls = new ArrayList<>();

    private Recording(boolean available) {
      this.available = available;
    }

    @Override
    public boolean isAvailable() {
      return available;
    }

    @Override
    public boolean set(GlowLayer layer, EntityRef entity, PlayerRef viewer, GlowColor color) {
      calls.add("set " + color);
      return true;
    }

    @Override
    public boolean unset(GlowLayer layer, EntityRef entity, PlayerRef viewer) {
      calls.add("unset");
      return true;
    }

    @Override
    public boolean unset(GlowLayer layer, UUID targetId, int runtimeEntityId, PlayerRef viewer) {
      calls.add("unset");
      return true;
    }

    @Override
    public void clearLayer(GlowLayer layer) {
    }

    @Override
    public void discardViewer(UUID viewerId) {
    }
  }
}
