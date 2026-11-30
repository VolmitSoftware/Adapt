package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EquipmentSlot;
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

/** Unarmed leading Axes, second ability: Stolen Hatchet flings a disarmed axe back. */
class StolenHatchetTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillAxes.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private StolenHatchet learn(int level) {
    bench.ability("unarmed", "axes", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "axes", AbilitySlot.SECOND, StolenHatchet.class);
  }

  @Test
  void aDisarmedAxeFliesBackForFourAtTheFirstLevel() {
    learn(1);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_axe", 250));

    moves.finish(zombie, 1);

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void theTopLevelFlingsItForEight() {
    learn(3);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_axe", 250));

    moves.finish(zombie, 1);

    assertThat(zombie.damageTaken()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void aSwordIsNotFlung() {
    learn(3);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250));

    moves.finish(zombie, 1);

    assertThat(zombie.damageTaken()).isZero();
  }
}
