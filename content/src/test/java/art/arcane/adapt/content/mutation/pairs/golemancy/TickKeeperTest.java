package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemWorkStatus;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeBrewingStand;
import art.arcane.adapt.testkit.FakeFurnace;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/** A level 3 Tick Keeper reaches 4 blocks around a golem standing on block (3, Y, 0). */
class TickKeeperTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillChronos.class;
  }

  @Override
  String partner() {
    return "chronos";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void everyStationAroundAWorkingGolemAdvancesEachPulse() {
    learn(3);
    rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    FakeFurnace furnace = furnace("furnace", new BlockPos(6, SignatureBench.Y, 3));
    FakeFurnace smoker = furnace("smoker", new BlockPos(0, SignatureBench.Y, -3));
    FakeBrewingStand stand = brewing(new BlockPos(3, SignatureBench.Y + 1, 4));

    handler(TickKeeper.class).pulse(bench.player);
    bench.advance(2);

    assertThat(furnace.cookTime()).isPositive();
    assertThat(smoker.cookTime()).isPositive();
    assertThat(stand.brewingTime()).isLessThan(400);
  }

  @Test
  void aWorkingGolemGivesEveryCropAroundItAGrowthRoll() {
    learn(3);
    rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    List<BlockPos> bed = new ArrayList<>();
    for (int x = -1; x <= 7; x++) {
      for (int z = -4; z <= 4; z++) {
        BlockPos crop = new BlockPos(x, SignatureBench.Y, z);
        bench.world.set(crop, new FakeBlockState(Id.minecraft("wheat"), Map.of("age", "0")));
        bed.add(crop);
      }
    }

    handler(TickKeeper.class).pulse(bench.player);
    bench.advance(2);

    assertThat(bed.stream().filter((BlockPos crop) -> bench.world.blockAt(crop).state().age() > 0).count())
        .isGreaterThanOrEqualTo(10L);
  }

  @Test
  void aHarvesterWaitingForItsCropsStillCarriesTheAura() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.HARVESTER, 3.5D, 0.5D);
    when(golem.handle().workStatus()).thenReturn(GolemWorkStatus.WAITING);
    FakeFurnace furnace = furnace("furnace", new BlockPos(4, SignatureBench.Y, 1));

    handler(TickKeeper.class).pulse(bench.player);
    bench.advance(2);

    assertThat(furnace.cookTime()).isPositive();
  }

  @Test
  void aGolemOutOfWorkModeSpeedsNothing() {
    learn(3);
    rig.golem(GolemBody.COPPER, GolemCoreType.HARVESTER, 3.5D, 0.5D).mode(GolemMode.FOLLOW);
    FakeFurnace furnace = furnace("furnace", new BlockPos(4, SignatureBench.Y, 1));

    handler(TickKeeper.class).pulse(bench.player);
    bench.advance(2);

    assertThat(furnace.cookTime()).isZero();
  }

  private FakeFurnace furnace(String type, BlockPos pos) {
    bench.world.set(pos, FakeBlockState.of(type));
    FakeFurnace furnace = bench.world.furnace(pos);
    furnace.setBurnTime(200);
    furnace.setCookTimeTotal(200);
    furnace.setCookTime(0);
    furnace.setSmelting(FakeItem.of("beef"));
    return furnace;
  }

  private FakeBrewingStand brewing(BlockPos pos) {
    bench.world.set(pos, FakeBlockState.of("brewing_stand"));
    FakeBrewingStand stand = bench.world.brewingStand(pos);
    stand.setBrewingTime(400);
    return stand;
  }
}
