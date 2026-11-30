package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Architect, first ability: Landing Pad lays a glass floor under a pearl landing over a drop. */
class LandingPadTest {
  private static final Id GLASS = Id.minecraft("tinted_glass");
  private static final int FLOOR_Y = SignatureBench.Y - 1;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPearlOverADropLaysOneGlassBlockAtTheFirstLevel() {
    bench.ability("rift", "architect", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "architect", AbilitySlot.FIRST, LandingPad.class)).isNotNull();

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.world.blockAt(40, FLOOR_Y, 0).type()).isEqualTo(GLASS);
    assertThat(bench.world.blockAt(41, FLOOR_Y, 0).type().isAir()).isTrue();
  }

  @Test
  void theSecondLevelLaysAThreeByThreeFloorThatGoesAway() {
    bench.ability("rift", "architect", AbilitySlot.FIRST, 2);

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    int glass = 0;
    for (int x = 39; x <= 41; x++) {
      for (int z = -1; z <= 1; z++) {
        glass += GLASS.equals(bench.world.blockAt(x, FLOOR_Y, z).type()) ? 1 : 0;
      }
    }
    assertThat(glass).isEqualTo(9);
    bench.advance(120);
    assertThat(bench.world.blockAt(40, FLOOR_Y, 0).type().isAir()).isTrue();
  }

  @Test
  void solidGroundABlinkOrNoAbilityLayNothing() {
    bench.ability("rift", "architect", AbilitySlot.FIRST, 3);
    bench.world.set(40, FLOOR_Y - 2, 0, "stone");
    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));
    assertThat(bench.world.blockAt(40, FLOOR_Y, 0).type().isAir()).as("ground two below").isTrue();

    Loc open = new Loc(bench.world, 20.5D, SignatureBench.Y, 0.5D);
    RiftArrivalMoves.blink(bench, open);
    assertThat(bench.world.blockAt(20, FLOOR_Y, 0).type().isAir()).as("blink").isTrue();
  }

  @Test
  void withoutTheAbilityNoFloor() {
    bench.kit.mutate("rift", "architect");

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.world.blockAt(40, FLOOR_Y, 0).type().isAir()).isTrue();
  }
}
