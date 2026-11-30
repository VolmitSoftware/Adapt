package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Discovery, third ability: Sifting Fists turns up finds in soft ground. */
class SiftingFistsTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillDiscovery.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private SiftingFists learn(int level) {
    bench.ability("unarmed", "discovery", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "discovery", AbilitySlot.THIRD, SiftingFists.class);
  }

  private void dig(String type) {
    bench.world.set(new BlockPos(0, SignatureBench.Y, 1), FakeBlockState.of(type));
    bench.breakBlock(bench.world.blockAt(0, SignatureBench.Y, 1));
  }

  @Test
  void diggingGravelByHandCanTurnUpAFind() {
    learn(1).getConfig().chanceByLevel[0] = 1D;

    dig("gravel");

    assertThat(bench.world.items()).isNotEmpty();
  }

  @Test
  void theTopLevelChanceIsFourPercent() {
    SiftingFists fists = learn(3);

    assertThat(fists.getConfig().chanceByLevel[2]).isEqualTo(0.04D);
  }

  @Test
  void stoneTurnsUpNothing() {
    learn(3).getConfig().chanceByLevel[2] = 1D;

    dig("stone");

    assertThat(bench.world.items()).isEmpty();
  }
}
