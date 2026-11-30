package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Architect, third ability: Ladder Arrow lays ladders down a wall from where an arrow struck. */
class LadderArrowTest {
  private static final Id LADDER = Id.minecraft("ladder");
  private static final int GROUND = SignatureBench.Y - 1;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillArchitect.class));
    archery = new Archery(bench);
    for (int y = GROUND; y <= GROUND + 12; y++) {
      bench.world.set(new BlockPos(0, y, 8), FakeBlockState.of("stone"));
    }
    bench.world.set(new BlockPos(0, GROUND, 7), FakeBlockState.of("stone"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowHighOnAWallLaysLaddersDownToTheGround() {
    bench.ability("ranged", "architect", AbilitySlot.THIRD, 1);
    bench.player.inventory().setOffHand(new FakeItem(LADDER, 16));

    archery.hitBlock(archery.loose(), new BlockPos(0, GROUND + 5, 8), BlockFace.NORTH);

    for (int y = GROUND + 1; y <= GROUND + 5; y++) {
      assertThat(bench.world.blockAt(0, y, 7).type()).isEqualTo(LADDER);
      assertThat(bench.world.blockAt(0, y, 7).state().property("facing")).isEqualTo("north");
    }
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(11);
  }

  @Test
  void theRungCapStopsTheLineShort() {
    bench.ability("ranged", "architect", AbilitySlot.THIRD, 1);
    bench.player.inventory().setOffHand(new FakeItem(LADDER, 16));

    archery.hitBlock(archery.loose(), new BlockPos(0, GROUND + 10, 8), BlockFace.NORTH);

    assertThat(bench.world.blockAt(0, GROUND + 10, 7).type()).isEqualTo(LADDER);
    assertThat(bench.world.blockAt(0, GROUND + 5, 7).type()).isEqualTo(LADDER);
    assertThat(bench.world.blockAt(0, GROUND + 4, 7).isAir()).isTrue();
  }

  @Test
  void withoutLaddersInHandNothingIsLaid() {
    bench.ability("ranged", "architect", AbilitySlot.THIRD, 3);

    archery.hitBlock(archery.loose(), new BlockPos(0, GROUND + 5, 8), BlockFace.NORTH);

    assertThat(bench.world.blockAt(0, GROUND + 5, 7).isAir()).isTrue();
  }
}
