package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.motion.GravityPort;
import art.arcane.adapt.api.motion.RestoreReason;
import art.arcane.adapt.api.motion.ShiftSpec;
import art.arcane.adapt.api.motion.Turn;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.declare.GravityDeclarations;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** A masterworked Gravity Shift costs the max-level exhaustion and can shift again at once after returning. */
class ArchitectGravityShiftMasterworkTest {
  private static final Binding TURN = GravityDeclarations.BINDINGS.get(0);

  @TempDir
  Path data;

  private final Frames frames = new Frames();
  private TestAdapt adapt;
  private ArchitectGravityShift shift;
  private FakePlayer plain;
  private FakePlayer master;

  @BeforeEach
  void start() {
    AdaptPorts.install(GravityPort.class, frames);
    TestPlatform platform = TestPlatform.builder(data).build();
    plain = platform.player("Plain", 0.5D, 61D, 0.5D);
    master = platform.player("Master", 20.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillArchitect.class));
    shift = (ArchitectGravityShift) AdaptCore.get().getAdaptServer().getSkillRegistry().getAdaptation(ArchitectGravityShift.ID);
    learnMax(adapt.join(plain));
    learnMax(adapt.join(master));
    PlayerProfile owner = AdaptApi.players().require(master);
    owner.skill(SkillArchitect.ID).setLevel(100);
    assertThat(owner.masterwork(SkillArchitect.ID).succeeded()).isTrue();
  }

  @AfterEach
  void stop() {
    adapt.close();
    AdaptPorts.uninstall(GravityPort.class);
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedShiftCostsTheSameExhaustionAsAMaxLevelShift() {
    plain.setExhaustion(0F);
    master.setExhaustion(0F);

    shift.press(plain, TURN);
    shift.press(master, TURN);

    assertThat(frames.depth(plain)).isEqualTo(1);
    assertThat(frames.depth(master)).isEqualTo(1);
    assertThat(plain.exhaustion()).isPositive();
    assertThat(master.exhaustion()).isEqualTo(plain.exhaustion());
  }

  @Test
  void aMasterworkedShiftHasNoWaitAfterReturningToWorldGravity() {
    for (FakePlayer player : List.of(plain, master)) {
      shift.press(player, TURN);
      shift.press(player, TURN);
      assertThat(frames.depth(player)).isZero();
      shift.press(player, TURN);
    }

    assertThat(frames.depth(plain)).isZero();
    assertThat(frames.depth(master)).isEqualTo(1);
  }

  private void learnMax(AdaptPlayer profile) {
    profile.getData().getSkillLine("architect").setAdaptation(shift, shift.getMaxLevel());
  }

  /** Gravity frames where every turn flips the player between world gravity and one wall. */
  private static final class Frames implements GravityPort {
    private final Map<UUID, Integer> depths = new HashMap<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public boolean turn(PlayerRef player, Turn turn, ShiftSpec spec) {
      depths.put(player.uuid(), depth(player) == 0 ? 1 : 0);
      return true;
    }

    @Override
    public int depth(PlayerRef player) {
      return depths.getOrDefault(player.uuid(), 0);
    }

    @Override
    public void restore(PlayerRef player, RestoreReason reason) {
      depths.put(player.uuid(), 0);
    }
  }
}
