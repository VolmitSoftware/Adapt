package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Enchanting, first ability: Harvest Lore pays experience for Harvest &amp; Replant crops. */
class HarvestLoreTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private int next;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    FakeBreakWaves.uninstall();
    bench.close();
  }

  @Test
  void everyFifthCropDropsAnExperiencePointAtTheFirstLevel() {
    bench.ability("herbalism", "enchanting", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("herbalism", "enchanting", AbilitySlot.FIRST, HarvestLore.class)).isNotNull();
    HerbalismG2Tests.learnReplant(bench);

    pick(4);
    assertThat(bench.world.experience()).isEmpty();
    pick(1);

    assertThat(bench.world.experience()).containsExactly(1);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void cropsSweptAsAWavePayOnceTheWaveEnds() {
    FakeBreakWaves.install();
    bench.ability("herbalism", "enchanting", AbilitySlot.FIRST, 3);
    HerbalismG2Tests.learnReplant(bench);

    pick(6);

    assertThat(bench.world.experience()).containsExactly(1, 1);
  }

  @Test
  void theTopLevelPaysEveryThirdCrop() {
    bench.ability("herbalism", "enchanting", AbilitySlot.FIRST, 3);
    HerbalismG2Tests.learnReplant(bench);

    pick(6);

    assertThat(bench.world.experience()).containsExactly(1, 1);
  }

  @Test
  void cropsTakenWithoutHarvestAndReplantPayNothing() {
    bench.ability("herbalism", "enchanting", AbilitySlot.FIRST, 3);

    pick(6);

    assertThat(bench.world.experience()).isEmpty();
  }

  private void pick(int crops) {
    for (int i = 0; i < crops; i++) {
      HerbalismG2Tests.click(bench, HerbalismG2Tests.crop(bench, 2 + next, 0, 7));
      next++;
      bench.advance(10);
      bench.player.setCooldown(Id.minecraft("iron_hoe"), 0);
    }
  }
}
