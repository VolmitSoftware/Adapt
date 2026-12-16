package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.content.adaptation.pickaxe.PickaxeChisel;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.ChiselOdds;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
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

/** Unarmed leading Pickaxe, first ability: Knuckle Chisel chisels ore by hand. */
class KnuckleChiselTest {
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
    ChiselOdds.breakChance(0D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private KnuckleChisel learn(int level) {
    bench.ability("unarmed", "pickaxe", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "pickaxe", AbilitySlot.FIRST, KnuckleChisel.class);
  }

  private BlockRef ore(String type) {
    bench.world.set(new BlockPos(0, SignatureBench.Y, 1), FakeBlockState.of(type));
    return bench.world.blockAt(0, SignatureBench.Y, 1);
  }

  @Test
  void repeatedPunchesAndChangingToolsCannotPayForTheSameOreTwice() {
    KnuckleChisel fists = learn(1);
    PairCooldowns.set(fists, 0);
    fists.getConfig().chiselChance = 10D;
    BlockRef ore = ore("diamond_ore");

    for (int i = 0; i < 10; i++) {
      moves.punch(ore);
    }

    assertThat(bench.count(Id.minecraft("diamond"))).isEqualTo(1);
    assertThat(ore.type()).isEqualTo(Id.minecraft("diamond_ore"));
    assertThat(PickaxeChisel.admits(bench.player, ore, FakeItem.tool("iron_pickaxe", 250))).isFalse();
    assertThat(PickaxeChisel.admits(bench.player, bench.world.set(1, SignatureBench.Y, 1, "diamond_ore")
        .blockAt(1, SignatureBench.Y, 1), FakeItem.tool("iron_pickaxe", 250))).isTrue();
  }

  @Test
  void aMissDoesNotSpendTheChip() {
    KnuckleChisel fists = learn(1);
    PairCooldowns.set(fists, 0);
    BlockRef ore = ore("iron_ore");
    fists.getConfig().chiselChance = 0D;
    moves.punch(ore);
    fists.getConfig().chiselChance = 10D;
    moves.punch(ore);
    assertThat(bench.count(Id.minecraft("raw_iron"))).isOne();
  }

  @Test
  void cannotChipReplacedOre() {
    learn(3).getConfig().chiselChance = 10D;
    moves.punch(moves.place(0, SignatureBench.Y, 1, "diamond_ore"));
    assertThat(bench.count(Id.minecraft("diamond"))).isZero();
  }

  @Test
  void aPunchOnAnOreChiselsRawOreAtTheFirstLevel() {
    learn(1).getConfig().chiselChance = 10D;

    moves.punch(ore("iron_ore"));

    assertThat(bench.count(Id.minecraft("raw_iron"))).isEqualTo(1);
  }

  @Test
  void aPunchCracksTheOreAsOreChiselDoes() {
    learn(1).getConfig().chiselChance = 0D;
    ChiselOdds.breakChance(1D);

    moves.punch(ore("iron_ore"));

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).type()).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void theSecondLevelSmeltsIronIntoIngots() {
    learn(2).getConfig().chiselChance = 10D;

    moves.punch(ore("iron_ore"));

    assertThat(bench.count(Id.minecraft("iron_ingot"))).isEqualTo(1);
  }

  @Test
  void stoneGivesNothing() {
    learn(3).getConfig().chiselChance = 10D;

    moves.punch(ore("stone"));

    assertThat(bench.world.items()).isEmpty();
  }
}
