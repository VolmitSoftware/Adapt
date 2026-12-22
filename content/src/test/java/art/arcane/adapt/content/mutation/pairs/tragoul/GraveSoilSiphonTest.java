package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Excavation, third ability: Grave Soil Siphon heals you more on soft diggable ground. */
class GraveSoilSiphonTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private CrimsonTide siphon;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillExcavation.class));
    siphon = OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void grassAddsAQuarterOfTheSiphonAtTheFirstLevel() {
    bench.ability("tragoul", "excavation", AbilitySlot.THIRD, 1);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    assertThat(bench.handler("tragoul", "excavation", AbilitySlot.THIRD, GraveSoilSiphon.class)).isNotNull();

    double stone = gainOn("stone");
    double grass = gainOn("grass_block");

    assertThat(grass - stone).isCloseTo(2D * siphon.getHealPercent(3) * 0.25D, within(1.0E-9D));
  }

  @Test
  void soulSoilStillCounts() {
    bench.ability("tragoul", "excavation", AbilitySlot.THIRD, 1);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);

    double stone = gainOn("stone");
    double soul = gainOn("soul_soil");

    assertThat(soul - stone).isCloseTo(2D * siphon.getHealPercent(3) * 0.25D, within(1.0E-9D));
  }

  @Test
  void theTopLevelAddsMore() {
    bench.ability("tragoul", "excavation", AbilitySlot.THIRD, 3);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);

    double stone = gainOn("stone");
    double sand = gainOn("sand");

    assertThat(sand - stone).isCloseTo(2D * siphon.getHealPercent(3) * 0.75D, within(1.0E-9D));
  }

  @Test
  void aPlayerWhoHasNotLearnedItGainsNoMore() {
    bench.kit.mutate("tragoul", "excavation");
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);

    double stone = gainOn("stone");
    double dirt = gainOn("dirt");

    assertThat(dirt).isCloseTo(stone, within(1.0E-9D));
  }

  private double gainOn(String ground) {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of(ground));
    bench.player.setHealth(10D);
    bench.kit.hit(bench.player, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 2D, false);
    bench.advance(2);
    return bench.player.health() - 10D;
  }

  @Test
  void eachSoftGroundStepsWithItsOwnSound() {
    assertThat(GraveSoilSiphon.stepSound(Id.minecraft("sand"))).isEqualTo(Id.minecraft("block.sand.step"));
    assertThat(GraveSoilSiphon.stepSound(Id.minecraft("soul_soil"))).isEqualTo(Id.minecraft("block.soul_soil.step"));
    assertThat(GraveSoilSiphon.stepSound(Id.minecraft("coarse_dirt"))).isEqualTo(Id.minecraft("block.gravel.step"));
  }
}
