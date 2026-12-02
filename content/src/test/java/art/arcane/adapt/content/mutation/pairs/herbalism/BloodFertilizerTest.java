package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Tragoul, second ability: Blood Fertilizer pays for growth with blood when food is low. */
class BloodFertilizerTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private BloodFertilizer fertilizer;
  private CrimsonTide tide;
  private int field;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void hungryPlayersGrowCropsWithBlood() {
    learn(1);
    bench.player.setFoodLevel(5);

    double full = tide.blood(bench.player);
    fertilizer.onTick();

    assertThat(grown()).isPositive();
    assertThat(tide.blood(bench.player)).isLessThan(full);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelGrowsMoreStepsPerBlood() {
    learn(3);
    bench.player.setFoodLevel(5);

    fertilizer.onTick();

    assertThat(grown()).isPositive();
  }

  @Test
  void fedPlayersLeaveBloodAlone() {
    learn(3);
    bench.player.setFoodLevel(20);
    double full = tide.blood(bench.player);

    fertilizer.onTick();

    assertThat(grown()).isZero();
    assertThat(tide.blood(bench.player)).isEqualTo(full);
  }

  private void learn(int level) {
    bench.ability("herbalism", "tragoul", AbilitySlot.SECOND, level);
    fertilizer = bench.handler("herbalism", "tragoul", AbilitySlot.SECOND, BloodFertilizer.class);
    Wildgrowth wildgrowth = bench.upgrade("herbalism", Wildgrowth.class, 1);
    plant((int) Math.ceil(wildgrowth.getRadius(1)));
    tide = bench.upgrade("tragoul", CrimsonTide.class, 3);
    tide.fill(bench.player, 20D);
  }

  /** Wheat over Wildgrowth's whole radius, so every random sample lands on a crop. */
  private void plant(int radius) {
    field = radius;
    for (int x = -field; x <= field; x++) {
      for (int z = -field; z <= field; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y, z), FakeBlockState.of("wheat").with("age", "0"));
      }
    }
  }

  private int grown() {
    int grown = 0;
    for (int x = -field; x <= field; x++) {
      for (int z = -field; z <= field; z++) {
        grown += bench.world.blockAt(x, SignatureBench.Y, z).state().age();
      }
    }
    return grown;
  }
}
