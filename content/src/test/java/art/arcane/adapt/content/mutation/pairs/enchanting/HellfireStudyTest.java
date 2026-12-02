package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Nether, third ability: Hellfire Study charges the held book from Nether experience. */
class HellfireStudyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @Test
  void fivePickupsInTheNetherRaiseTheBookAtTheFirstLevel() {
    bench.ability("enchanting", "nether", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "nether", AbilitySlot.THIRD, HellfireStudy.class)).isNotNull();
    bench.world.environment(Environment.NETHER, 1L);
    bench.player.holding(Moves.book("sharpness", 1));

    collect(4);
    assertThat(level()).isEqualTo(1);
    collect(1);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void theTopLevelNeedsThree() {
    bench.ability("enchanting", "nether", AbilitySlot.THIRD, 3);
    bench.world.environment(Environment.NETHER, 1L);
    bench.player.holding(Moves.book("sharpness", 1));

    collect(3);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void overworldExperienceChargesTheBookToo() {
    bench.ability("enchanting", "nether", AbilitySlot.THIRD, 1);
    bench.player.holding(Moves.book("sharpness", 1));

    collect(5);

    assertThat(level()).isEqualTo(2);
  }

  private void collect(int times) {
    for (int i = 0; i < times; i++) {
      bench.adapt.post(new PlayerExpChangeEvent(bench.player, 10));
    }
  }

  private int level() {
    return bench.player.inventory().mainHand().storedEnchantments().get(SHARPNESS);
  }
}
