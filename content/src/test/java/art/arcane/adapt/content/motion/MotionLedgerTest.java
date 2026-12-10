package art.arcane.adapt.content.motion;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.api.event.AdaptationUnlearnEvent;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class MotionLedgerTest {
  private static final Id DASH = Id.adapt("test/dash");
  private static final Id GLIDE = Id.adapt("test/glide");
  private static final Id SKILL = Id.adapt("test");

  private final Port port = new Port();
  private final MotionLedger.Listener listener = new MotionLedger.Listener();
  @TempDir
  Path data;
  private SignatureBench bench;
  private FakePlayer player;
  private FakePlayer other;
  private FakeWorld world;

  @BeforeEach
  void install() {
    AdaptPorts.install(MotionPort.class, port);
    bench = new SignatureBench(data, List.of(SkillAgility.class));
    world = bench.world;
    player = bench.player;
    other = bench.platform.player("Other", 4.5D, SignatureBench.Y, 0.5D);
  }

  @AfterEach
  void uninstall() {
    MotionLedger.reset(player);
    MotionLedger.reset(other);
    listener.on(new AdaptStoppingEvent());
    bench.close();
    AdaptPorts.uninstall(MotionPort.class);
  }

  @Test
  void grantsThroughTheLedgerAreRemembered() {
    MotionLedger.port().grant(player, DASH, MotionTuning.ofLevel(1));
    MotionLedger.port().grant(player, GLIDE, MotionTuning.ofLevel(2));
    MotionLedger.port().revoke(player, GLIDE);

    assertThat(MotionLedger.held(player.uuid())).containsExactly(DASH);
    assertThat(port.granted).containsExactly(DASH, GLIDE);
  }

  @Test
  void quittingRevokesEveryKernelOfThatPlayerOnly() {
    MotionLedger.port().grant(player, DASH, MotionTuning.ofLevel(1));
    MotionLedger.port().grant(player, GLIDE, MotionTuning.ofLevel(1));
    MotionLedger.port().grant(other, DASH, MotionTuning.ofLevel(1));

    listener.on(new PlayerQuitEvent(player));

    assertThat(port.revoked).containsExactlyInAnyOrder("Builder:" + DASH, "Builder:" + GLIDE);
    assertThat(MotionLedger.held(player.uuid())).isEmpty();
    assertThat(MotionLedger.held(other.uuid())).containsExactly(DASH);
  }

  @Test
  void changingWorldRevokesAndRunsTheResets() {
    AtomicInteger resets = new AtomicInteger();
    Object owner = new Object();
    MotionLedger.onReset(owner, (Object self, PlayerRef reset) -> resets.incrementAndGet());
    MotionLedger.port().grant(player, DASH, MotionTuning.ofLevel(1));

    listener.on(new PlayerChangedWorldEvent(player, world));

    assertThat(port.revoked).containsExactly("Builder:" + DASH);
    assertThat(resets).hasValue(1);
  }

  @Test
  void unlearningToZeroRevokesButLoweringALevelDoesNot() {
    MotionLedger.port().grant(player, DASH, MotionTuning.ofLevel(2));

    listener.on(new AdaptationUnlearnEvent(player, DASH, SKILL, 2, 1, 0L, true));
    assertThat(port.revoked).isEmpty();

    listener.on(new AdaptationUnlearnEvent(player, DASH, SKILL, 1, 0, 0L, true));
    assertThat(port.revoked).containsExactly("Builder:" + DASH);
  }

  @Test
  void aCooldownSurvivesUnlearningAnyAdaptationAndRelearning() {
    MotionLedger.port().grant(player, DASH, MotionTuning.ofLevel(1));
    port.charge(player, DASH, 0, 40);

    listener.on(new AdaptationUnlearnEvent(player, GLIDE, SKILL, 1, 0, 0L, true));
    MotionLedger.port().grant(player, DASH, MotionTuning.ofLevel(1));

    assertThat(port.revoked).containsExactly("Builder:" + DASH);
    assertThat(port.state(player, DASH).cooldownTicks()).isBetween(1, 40);
  }

  @Test
  void aCooldownSurvivesARelog() {
    MotionLedger.port().grant(player, DASH, MotionTuning.ofLevel(1));
    port.charge(player, DASH, 0, 40);

    listener.on(new PlayerQuitEvent(player));
    MotionLedger.port().grant(player, DASH, MotionTuning.ofLevel(1));

    assertThat(port.state(player, DASH).cooldownTicks()).isBetween(1, 40);
  }

  @Test
  void aKernelOffCooldownIsGrantedFresh() {
    MotionLedger.port().grant(player, DASH, MotionTuning.ofLevel(1));

    listener.on(new PlayerQuitEvent(player));
    MotionLedger.port().grant(player, DASH, MotionTuning.ofLevel(1));

    assertThat(port.state(player, DASH)).isEqualTo(MotionState.IDLE);
  }

  @Test
  void nothingIsRecordedWhereKernelsDoNotRun() {
    AdaptPorts.uninstall(MotionPort.class);

    MotionLedger.port().grant(player, DASH, MotionTuning.ofLevel(1));

    assertThat(MotionLedger.held(player.uuid())).isEmpty();
  }

  private static final class Port implements MotionPort {
    private final List<Id> granted = new ArrayList<>();
    private final List<String> revoked = new ArrayList<>();
    private final Map<String, MotionState> states = new HashMap<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
      granted.add(kernel);
      states.putIfAbsent(player.uuid() + ":" + kernel, MotionState.IDLE);
    }

    @Override
    public void revoke(PlayerRef player, Id kernel) {
      revoked.add(player.name() + ":" + kernel);
      states.remove(player.uuid() + ":" + kernel);
    }

    @Override
    public MotionState state(PlayerRef player, Id kernel) {
      return states.getOrDefault(player.uuid() + ":" + kernel, MotionState.IDLE);
    }

    @Override
    public void charge(PlayerRef player, Id kernel, int charges, int cooldownTicks) {
      states.computeIfPresent(player.uuid() + ":" + kernel,
          (String key, MotionState held) -> held.withCharges(charges).withCooldown(cooldownTicks));
    }
  }
}
