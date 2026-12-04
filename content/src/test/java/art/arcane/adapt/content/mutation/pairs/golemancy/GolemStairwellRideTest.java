package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.pairs.architect.GolemStairwell;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/** Architect leading Golemancy, second ability: golems ride Elevators that were built before the server started. */
class GolemStairwellRideTest {
  private static final DataKey<Integer> ELEVATOR = DataKey.adapt("elevator", DataCodecs.INT);

  @TempDir
  Path data;

  private SignatureBench bench;
  private GolemRig rig;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillGolemancy.class));
    rig = new GolemRig(bench);
  }

  @AfterEach
  void stop() {
    rig.close();
    bench.close();
  }

  @Test
  void aGolemRidesAnElevatorBuiltBeforeTheRestartToItsHomeFloor() {
    bench.ability("architect", "golemancy", AbilitySlot.SECOND, 3);
    GolemStairwell stairwell = bench.handler("architect", "golemancy", AbilitySlot.SECOND, GolemStairwell.class);
    int floor = SignatureBench.Y - 1;
    elevator(4, floor, 4);
    elevator(4, floor + 10, 4);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 4.5D, 4.5D);
    when(golem.state().home()).thenReturn(GolemAnchor.of(bench.world.uid(), 4, floor + 11, 4));

    stairwell.onTick();
    bench.advance(2);

    assertThat(golem.mob().location().y()).isEqualTo(floor + 11D);
  }

  private void elevator(int x, int y, int z) {
    BlockRef block = bench.world.blockAt(x, y, z);
    bench.world.set(x, y, z, "note_block");
    block.data().set(ELEVATOR, 8);
  }
}
