package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Pickaxe, first ability: Fast Hours hastes mining inside your field and extends it. */
class FastHoursTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id HASTE = Id.minecraft("haste");

  @Test
  void miningInsideYourFieldGivesHasteOne() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    dig();

    assertThat(haste()).isNotNull();
    assertThat(haste().amplifier()).isZero();
  }

  @Test
  void theTopLevelGivesHasteThree() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    dig();

    assertThat(haste().amplifier()).isEqualTo(2);
  }

  @Test
  void miningOutsideYourFieldGivesNoHaste() {
    learn(3);
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);

    dig();

    assertThat(haste()).isNull();
  }

  @Test
  void blocksBrokenInsideKeepTheFieldUpAfterItWouldEndForOneShard() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    bench.player.inventory().setItem(5, new FakeItem(StasisBench.AMETHYST_SHARD, 2));
    breakThreeInside();

    bench.advance(StasisBench.FIELD_TICKS + 2);
    bench.player.removeEffect(HASTE);
    dig();

    assertThat(haste()).isNotNull();
    assertThat(bench.count(StasisBench.AMETHYST_SHARD)).isEqualTo(1);
  }

  @Test
  void withoutAShardTheFieldEndsOnTimeAndSaysSoOnce() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    breakThreeInside();

    bench.advance(StasisBench.FIELD_TICKS + 2);
    bench.player.removeEffect(HASTE);
    dig();

    assertThat(haste()).isNull();
    assertThat(bench.player.actionBars()).filteredOn((String line) -> line.contains("amethyst shard")).hasSize(1);
  }

  @Test
  void aFieldWithNoBreaksEndsOnTime() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    bench.advance(StasisBench.FIELD_TICKS + 2);
    dig();

    assertThat(haste()).isNull();
  }

  private void learn(int level) {
    bench.ability("chronos", "pickaxe", AbilitySlot.FIRST, level);
    bench.handler("chronos", "pickaxe", AbilitySlot.FIRST, FastHours.class);
  }

  private void breakThreeInside() {
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    for (int x = 1; x <= 3; x++) {
      bench.world.set(x, 62, 0, "stone");
      bench.breakBlock(bench.world.blockAt(x, 62, 0));
    }
  }

  private void dig() {
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.world.set(1, 62, 1, "stone");
    bench.adapt.post(new BlockDamageEvent(bench.player, bench.world.blockAt(1, 62, 1),
        bench.player.inventory().mainHand(), false));
  }

  private EffectInstance haste() {
    return bench.player.effect(HASTE);
  }
}
