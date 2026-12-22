package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The plant set pair abilities share, and the plant search through it. */
class HerbalismPartsHooksTest {
  @TempDir
  Path data;

  @Test
  void isPlantKnowsGrassFlowersCropsCarpetsVinesAndLeavesButNotGroundOrNylium() {
    assertThat(HerbalismParts.isPlant(Id.minecraft("short_grass"))).isTrue();
    assertThat(HerbalismParts.isPlant(Id.minecraft("poppy"))).isTrue();
    assertThat(HerbalismParts.isPlant(Id.minecraft("wheat"))).isTrue();
    assertThat(HerbalismParts.isPlant(Id.minecraft("moss_carpet"))).isTrue();
    assertThat(HerbalismParts.isPlant(Id.minecraft("vine"))).isTrue();
    assertThat(HerbalismParts.isPlant(Id.minecraft("oak_leaves"))).isTrue();

    assertThat(HerbalismParts.isPlant(Id.minecraft("grass_block"))).isFalse();
    assertThat(HerbalismParts.isPlant(Id.minecraft("crimson_nylium"))).isFalse();
    assertThat(HerbalismParts.isPlant(Id.minecraft("stone"))).isFalse();
  }

  @Test
  void plantNearFindsAMossCarpet() {
    SignatureBench bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillStealth.class));
    try {
      bench.world.set(2, SignatureBench.Y, 0, "moss_carpet");

      BlockRef plant = HerbalismParts.plantNear(bench.player.location(), 3D, bench.player);

      assertThat(plant).isNotNull();
      assertThat(plant.type()).isEqualTo(Id.minecraft("moss_carpet"));
    } finally {
      bench.close();
    }
  }
}
