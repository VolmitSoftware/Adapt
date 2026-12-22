package art.arcane.adapt.content.input;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class BindingRouteClaimTest {
  private static final Binding BINDING = ArchitectDeclarations.BIND_CHALK_MODE;
  private static final Id OWNER = Id.adapt("test/claim");

  @TempDir
  Path data;
  private FakeBindings keys;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    keys = FakeBindings.install();
    keys.rebind(BINDING);
    bench = new SignatureBench(data, List.of(SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
    FakeBindings.uninstall();
  }

  @Test
  void aClaimTakesThePressFromTheDefaultListenerWhileItHolds() {
    AtomicInteger defaults = new AtomicInteger();
    AtomicInteger claimed = new AtomicInteger();
    AtomicBoolean holds = new AtomicBoolean(true);
    Subscription fallback = BindingRoute.on(BINDING, (PlayerRef player) -> true, (PlayerRef player) -> defaults.incrementAndGet());
    Subscription claim = BindingRoute.claim(BINDING, OWNER, (PlayerRef player) -> holds.get(),
        (PlayerRef player) -> claimed.incrementAndGet());
    try {
      press();
      assertThat(claimed.get()).isEqualTo(1);
      assertThat(defaults.get()).isZero();
      assertThat(BindingRoute.claimed(bench.player, BINDING)).isTrue();

      holds.set(false);
      press();
      assertThat(claimed.get()).isEqualTo(1);
      assertThat(defaults.get()).isEqualTo(1);
    } finally {
      claim.cancel();
      fallback.cancel();
    }
  }

  @Test
  void aCancelledClaimNoLongerTakesPresses() {
    Subscription claim = BindingRoute.claim(BINDING, OWNER, (PlayerRef player) -> true, (PlayerRef player) -> {
    });
    claim.cancel();

    assertThat(BindingRoute.claimed(bench.player, BINDING)).isFalse();
  }

  private void press() {
    keys.press(bench.player, BINDING);
    keys.release(bench.player, BINDING);
    bench.advance(2);
  }
}
