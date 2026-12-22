package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.content.adaptation.nether.NetherNetherrackMason;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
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
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Nether, second ability: Rock Breaker digs nether stone by hand. */
class RockBreakerTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillNether.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private RockBreaker learn(int level) {
    bench.ability("unarmed", "nether", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "nether", AbilitySlot.SECOND, RockBreaker.class);
  }

  private BlockRef block(String type) {
    bench.world.set(new BlockPos(0, SignatureBench.Y, 1), FakeBlockState.of(type));
    return bench.world.blockAt(0, SignatureBench.Y, 1);
  }

  private double speedBonus() {
    double total = 0D;
    for (art.arcane.adapt.platform.entity.AttributeMod modifier : bench.player.modifiers(Attributes.BLOCK_BREAK_SPEED)) {
      if (modifier.key().toString().contains("rock")) {
        total += modifier.amount();
      }
    }
    return total;
  }

  @Test
  void punchingNetherrackDigsAtThreeQuartersOfAPickaxesSpeedAtTheFirstLevel() {
    learn(1);

    moves.punch(block("netherrack"));

    assertThat(speedBonus()).isCloseTo((13.3D * 0.75D) - 1D, within(1.0E-6D));
  }

  @Test
  void theTopLevelDigsSoulSandAtOneAndAHalfTimesAShovelsSpeed() {
    learn(3);

    moves.punch(block("soul_sand"));

    assertThat(speedBonus()).isCloseTo(5D, within(1.0E-6D));
  }

  @Test
  void stoneGetsNoHelpAndNetherrackDropsByHand() {
    learn(1);

    moves.punch(block("stone"));
    assertThat(speedBonus()).isZero();
    // Netherrack Mason, kept from Nether, rolls its own bonus netherrack.
    assertThat(PlayerPreferences.set(bench.kit.mutated("unarmed", "nether").findKept(NetherNetherrackMason.ID.toString()),
        bench.profile, NetherNetherrackMason.DROPS, CommonPreferences.Toggle.OFF)).isTrue();
    assertThat(punchOut()).isTrue();
    bench.advance(2);

    assertThat(bench.count(Id.minecraft("netherrack"))).isEqualTo(1);
  }

  @Test
  void aBreakCancelledAfterAdaptKeepsTheNetherrackAndDropsNothing() {
    learn(3);
    assertThat(PlayerPreferences.set(bench.kit.mutated("unarmed", "nether").findKept(NetherNetherrackMason.ID.toString()),
        bench.profile, NetherNetherrackMason.DROPS, CommonPreferences.Toggle.OFF)).isTrue();
    bench.adapt.bus().register(this, BlockBreakEvent.class, EventPriority.HIGHEST, false,
        (BlockBreakEvent e) -> e.setCancelled(true));

    assertThat(punchOut()).isFalse();
    assertThat(punchOut()).isFalse();
    bench.advance(2);

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).type()).isEqualTo(Id.minecraft("netherrack"));
    assertThat(bench.count(Id.minecraft("netherrack"))).isZero();
  }

  /** Breaks netherrack by hand as a server does; vanilla drops nothing for a bare hand. */
  private boolean punchOut() {
    bench.world.drops(Id.minecraft("netherrack"), List.of());
    return bench.platform.protection().attemptBreak(bench.player, block("netherrack"));
  }
}
