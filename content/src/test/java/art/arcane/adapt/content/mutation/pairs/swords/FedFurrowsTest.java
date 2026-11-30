package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Herbalism, third ability: Fed Furrows grows the crops around a sword kill on grass. */
class FedFurrowsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillHerbalism.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aKillOnGrassGrowsTheCropsAroundTheBody() {
    learn(1);
    ground("grass_block");
    BlockPos crop = wheat(4, 0);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(age(crop)).isEqualTo(1);
  }

  @Test
  void theRadiusGrowsWithLevel() {
    learn(1);
    ground("grass_block");
    BlockPos edge = wheat(7, 0);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));
    assertThat(age(edge)).isZero();

    bench.kit.learn("swords", "herbalism", AbilitySlot.THIRD, 3);
    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));
    assertThat(age(edge)).isEqualTo(1);
  }

  @Test
  void aKillOnStoneGrowsNothing() {
    learn(3);
    ground("stone");
    BlockPos crop = wheat(3, 0);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(age(crop)).isZero();
  }

  private void learn(int level) {
    bench.ability("swords", "herbalism", AbilitySlot.THIRD, level);
    assertThat(bench.handler("swords", "herbalism", AbilitySlot.THIRD, FedFurrows.class)).isNotNull();
  }

  private void ground(String type) {
    bench.world.set(new BlockPos(2, SignatureBench.Y - 1, 0), FakeBlockState.of(type));
  }

  private BlockPos wheat(int x, int z) {
    BlockPos pos = new BlockPos(x, SignatureBench.Y, z);
    bench.world.set(pos, new FakeBlockState(Id.minecraft("wheat"), Map.of("age", "0")));
    return pos;
  }

  private int age(BlockPos pos) {
    return bench.world.blockAt(pos.x(), pos.y(), pos.z()).state().age();
  }
}
