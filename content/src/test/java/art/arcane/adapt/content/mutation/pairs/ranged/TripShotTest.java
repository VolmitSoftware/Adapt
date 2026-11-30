package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.BlockFace;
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

/** Ranged leading Stealth, second ability: Trip Shot sets off or silently breaks traps with an arrow. */
class TripShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private static final BlockPos PLATE = new BlockPos(0, SignatureBench.Y, 8);

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillStealth.class));
    archery = new Archery(bench);
    bench.world.set(PLATE, FakeBlockState.of("stone_pressure_plate"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstLevelSetsThePlateOff() {
    bench.ability("ranged", "stealth", AbilitySlot.SECOND, 1);

    archery.hitBlock(archery.loose(), PLATE, BlockFace.UP);

    assertThat(bench.world.blockAt(PLATE).state().property("powered")).isEqualTo("true");
  }

  @Test
  void fromTheSecondLevelThePlateBreaksSilently() {
    bench.ability("ranged", "stealth", AbilitySlot.SECOND, 2);

    archery.hitBlock(archery.loose(), PLATE, BlockFace.UP);

    assertThat(bench.world.blockAt(PLATE).isAir()).isTrue();
  }

  @Test
  void aTrapBeyondReachIsLeftAlone() {
    bench.ability("ranged", "stealth", AbilitySlot.SECOND, 1);
    BlockPos far = new BlockPos(0, SignatureBench.Y, 20);
    bench.world.set(far, FakeBlockState.of("tripwire"));

    archery.hitBlock(archery.loose(), far, BlockFace.UP);

    assertThat(bench.world.blockAt(far).state().property("powered")).isNotEqualTo("true");
  }
}
