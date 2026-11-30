package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Pickaxe, first ability: Deep Line pulls ores from deep fishing. */
class DeepLineTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillPickaxes.class, "pickaxe");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aDeepCatchCanBringUpOre() {
    DeepLine ability = sea.ability(AbilitySlot.FIRST, 1, DeepLine.class);
    ability.getConfig().bonusChance = 10D;
    int before = sea.bench.world.items().size();

    sea.catchFish("cod", 3D, -10D, 0.5D);

    assertThat(sea.bench.world.items()).hasSize(before + 2);
  }

  @Test
  void aShallowCatchBringsNoOre() {
    DeepLine ability = sea.ability(AbilitySlot.FIRST, 3, DeepLine.class);
    ability.getConfig().bonusChance = 10D;
    int before = sea.bench.world.items().size();

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.bench.world.items()).hasSize(before + 1);
  }
}
