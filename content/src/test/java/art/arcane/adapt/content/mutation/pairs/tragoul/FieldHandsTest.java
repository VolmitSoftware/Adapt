package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
/** TragOul leading Herbalism, second ability: Field Hands has idle servants on farmland harvest and replant. */
class FieldHandsTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ServantBench servants;

  @AfterEach
  void stop() {
    bench.close();
  }

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillHerbalism.class));
    servants = new ServantBench(bench);
  }

  @Test
  void twoServantsTendDifferentPlantsAndLeaveUnloadedCropsAlone() {
    bench.ability("tragoul", "herbalism", AbilitySlot.SECOND, 3);
    FieldHands hands = bench.handler("tragoul", "herbalism", AbilitySlot.SECOND, FieldHands.class);
    farmland(13);
    farmland(14);
    wheat(11, 7);
    wheat(12, 7);
    wheat(16, 7);
    bench.world.unloadChunk(1, 0);
    servants.servantAt(13.5D, 0.5D);
    servants.servantAt(14.5D, 0.5D);

    hands.onTick();

    assertThat(bench.world.blockAt(11, Y, 0).state().age()).isZero();
    assertThat(bench.world.blockAt(12, Y, 0).state().age()).isZero();
    assertThat(bench.world.blockAt(16, Y, 0).state().age()).isEqualTo(7);
  }

  @Test
  void anIdleServantOnFarmlandHarvestsAndReplantsARipeCrop() {
    bench.ability("tragoul", "herbalism", AbilitySlot.SECOND, 1);
    FieldHands hands = bench.handler("tragoul", "herbalism", AbilitySlot.SECOND, FieldHands.class);
    farmland(10);
    wheat(13, 7);
    servants.servantAt(10.5D, 0.5D);

    hands.onTick();

    assertThat(bench.world.blockAt(13, Y, 0).state().age()).isZero();
    assertThat(bench.world.items()).isNotEmpty();
  }

  @Test
  void aServantWithItsFeetInsideTheFarmlandHarvests() {
    bench.ability("tragoul", "herbalism", AbilitySlot.SECOND, 1);
    FieldHands hands = bench.handler("tragoul", "herbalism", AbilitySlot.SECOND, FieldHands.class);
    bench.world.set(new BlockPos(10, Y, 0), FakeBlockState.of("farmland"));
    bench.world.set(new BlockPos(13, Y + 1, 0), new FakeBlockState(Id.minecraft("wheat"), Map.of("age", "7")));
    ServantTestRaise.raise(servants.pack, bench.player, new Loc(bench.world, 10.5D, Y + 0.9375D, 0.5D), 600);

    hands.onTick();

    assertThat(bench.world.blockAt(13, Y + 1, 0).state().age()).isZero();
  }

  @Test
  void aCropPastTheReachStaysAndAnUnripeCropIsLeft() {
    bench.ability("tragoul", "herbalism", AbilitySlot.SECOND, 1);
    FieldHands hands = bench.handler("tragoul", "herbalism", AbilitySlot.SECOND, FieldHands.class);
    farmland(10);
    wheat(17, 7);
    wheat(12, 3);
    servants.servantAt(10.5D, 0.5D);

    hands.onTick();

    assertThat(bench.world.blockAt(17, Y, 0).state().age()).isEqualTo(7);
    assertThat(bench.world.blockAt(12, Y, 0).state().age()).isEqualTo(3);
  }

  @Test
  void aServantOffTheFarmlandDoesNotHarvest() {
    bench.ability("tragoul", "herbalism", AbilitySlot.SECOND, 3);
    FieldHands hands = bench.handler("tragoul", "herbalism", AbilitySlot.SECOND, FieldHands.class);
    bench.world.set(new BlockPos(10, Y - 1, 0), FakeBlockState.of("dirt"));
    wheat(12, 7);
    servants.servantAt(10.5D, 0.5D);

    hands.onTick();

    assertThat(bench.world.blockAt(12, Y, 0).state().age()).isEqualTo(7);
  }

  private void farmland(int x) {
    bench.world.set(new BlockPos(x, Y - 1, 0), FakeBlockState.of("farmland"));
  }

  private void wheat(int x, int age) {
    bench.world.set(new BlockPos(x, Y, 0), new FakeBlockState(Id.minecraft("wheat"), Map.of("age", Integer.toString(age))));
  }
}
