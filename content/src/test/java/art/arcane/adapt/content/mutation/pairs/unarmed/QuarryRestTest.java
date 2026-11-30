package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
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

/** Unarmed leading Pickaxe, third ability: Quarry Rest repairs pickaxes while meditating underground. */
class QuarryRestTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillPickaxes.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private QuarryRest learn(int level) {
    bench.ability("unarmed", "pickaxe", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "pickaxe", AbilitySlot.THIRD, QuarryRest.class);
  }

  private FakeItem pickaxe() {
    FakeItem pick = FakeItem.tool("iron_pickaxe", 250);
    pick.setDamage(100);
    bench.player.inventory().setItem(3, pick);
    return pick;
  }

  @Test
  void meditatingUnderStoneRepairsOneAtTheFirstLevel() {
    QuarryRest rest = learn(1);
    bench.world.set(new BlockPos(0, SignatureBench.Y + 4, 0), FakeBlockState.of("stone"));
    pickaxe();
    moves.meditate();

    rest.onTick();

    assertThat(bench.player.inventory().item(3).damage()).isEqualTo(99);
  }

  @Test
  void theTopLevelRepairsThree() {
    QuarryRest rest = learn(3);
    bench.world.set(new BlockPos(0, SignatureBench.Y + 4, 0), FakeBlockState.of("stone"));
    pickaxe();
    moves.meditate();

    rest.onTick();

    assertThat(bench.player.inventory().item(3).damage()).isEqualTo(97);
  }

  @Test
  void underOpenSkyNothingIsRepaired() {
    QuarryRest rest = learn(3);
    pickaxe();
    moves.meditate();

    rest.onTick();

    assertThat(bench.player.inventory().item(3).damage()).isEqualTo(100);
  }
}
