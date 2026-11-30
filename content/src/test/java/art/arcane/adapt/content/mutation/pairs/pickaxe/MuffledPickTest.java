package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.block.BlockReceiveGameEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Stealth, first ability: Muffled Pick keeps sculk from hearing sneaking mining. */
class MuffledPickTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillStealth.class));
    bench.kit.mutate("pickaxe", "stealth");
    PickaxeKit.pickaxe(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theTopLevelHidesEverySneakingBreakFromASensor() {
    bench.kit.learn("pickaxe", "stealth", AbilitySlot.FIRST, 3);
    bench.player.setSneaking(true);

    assertThat(heard().isCancelled()).isTrue();
  }

  @Test
  void standingMiningIsHeard() {
    bench.kit.learn("pickaxe", "stealth", AbilitySlot.FIRST, 3);

    assertThat(heard().isCancelled()).isFalse();
  }

  private BlockReceiveGameEvent heard() {
    return bench.adapt.post(new BlockReceiveGameEvent(bench.world.set(4, 60, 4, "sculk_sensor").blockAt(4, 60, 4),
        Id.minecraft("block_destroy"), bench.player));
  }
}
