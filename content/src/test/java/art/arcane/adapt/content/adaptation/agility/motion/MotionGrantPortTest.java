package art.arcane.adapt.content.adaptation.agility.motion;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A grant shared for the whole JVM follows the motion port Adapt runs with now, not the one of an earlier start. */
class MotionGrantPortTest {
  private static final Id KERNEL = Id.adapt("test/port_follow");
  private static final Id OWNER = Id.adapt("test/owner");
  private static final Id KEPT = Id.adapt("test/kept");

  @TempDir
  Path data;
  private SignatureBench bench;

  @AfterEach
  void stop() {
    MotionGrant.of(KERNEL).clear(OWNER);
    MotionGrant.of(KERNEL).clear(KEPT);
    if (bench != null) {
      bench.close();
    }
    AdaptPorts.uninstall(MotionPort.class);
  }

  @Test
  void aNewPortGetsTheListenerAndTheGrantAgain() {
    MotionGrant grant = MotionGrant.of(KERNEL);
    grant.onAct(KEPT, (PlayerRef player, MotionResult result) -> {
    });
    grant.onAct(OWNER, (PlayerRef player, MotionResult result) -> {
    });
    Port first = new Port();
    AdaptPorts.install(MotionPort.class, first);
    bench = new SignatureBench(data, List.of(SkillAgility.class));
    PlayerRef player = bench.player;
    grant.sync(player, OWNER, MotionTuning.ofLevel(1));
    assertThat(first.listened).containsExactly(KERNEL);
    assertThat(first.granted).containsExactly(KERNEL);

    Port second = new Port();
    AdaptPorts.install(MotionPort.class, second);
    grant.sync(player, OWNER, MotionTuning.ofLevel(1));

    assertThat(second.listened).containsExactly(KERNEL);
    assertThat(second.granted).containsExactly(KERNEL);
  }

  private static final class Port implements MotionPort {
    private final List<Id> listened = new ArrayList<>();
    private final List<Id> granted = new ArrayList<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
      granted.add(kernel);
    }

    @Override
    public Subscription onAct(Id kernel, MotionListener listener) {
      listened.add(kernel);
      return Subscription.NONE;
    }
  }
}
