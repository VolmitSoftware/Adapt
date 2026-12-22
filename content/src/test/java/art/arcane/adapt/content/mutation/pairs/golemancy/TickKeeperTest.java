package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.chronos.ChronosAccelerate;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.node.NodeCuboid;
import art.arcane.adapt.content.golem.node.NodeIndex;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeRecord;
import art.arcane.adapt.content.mutation.pairs.ActivityClock;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerChatEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeBrewingStand;
import art.arcane.adapt.testkit.FakeFurnace;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

/** A level 3 Tick Keeper runs a working golem's whole node area at 4x while its owner is near and active. */
class TickKeeperTest extends GolemAbilityTest {
  private static final int AREA = 2;
  private static final long IDLE = 120_000L;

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
  void aWorkingGolemSpeedsEveryStationInItsNodeArea() {
    learn(3);
    ready();
    FakeFurnace furnace = furnace("furnace", new BlockPos(5, SignatureBench.Y, 0));
    FakeFurnace smoker = furnace("smoker", new BlockPos(1, SignatureBench.Y, -2));
    FakeBrewingStand stand = brewing(new BlockPos(3, SignatureBench.Y, 2));

    pulse();

    assertThat(furnace.cookTime()).isEqualTo(60);
    assertThat(smoker.cookTime()).isEqualTo(60);
    assertThat(stand.brewingTime()).isEqualTo(340);
  }

  @Test
  void aWorkingGolemGivesEveryCropInTheAreaARoll() {
    learn(3);
    ready();
    List<BlockPos> bed = bed(3);

    pulse();

    assertThat(bed.stream().filter((BlockPos crop) -> bench.world.blockAt(crop).state().age() > 0).count()).isEqualTo(bed.size());
  }

  @Test
  void levelOneSpeedsStationsLessThanLevelThree() {
    learn(1);
    ready();
    FakeFurnace furnace = furnace("furnace", new BlockPos(5, SignatureBench.Y, 0));

    pulse();

    assertThat(furnace.cookTime()).isEqualTo(20);
  }

  @Test
  void cropsOutsideTheNodeAreaAreLeftAlone() {
    learn(3);
    ready();
    BlockPos far = new BlockPos(20, SignatureBench.Y, 0);
    bench.world.set(far, new FakeBlockState(Id.minecraft("wheat"), Map.of("age", "0")));

    pulse();

    assertThat(bench.world.blockAt(far).state().age()).isZero();
  }

  @Test
  void aGolemOutOfWorkModeSpeedsNothing() {
    learn(3);
    ready().mode(GolemMode.FOLLOW);
    FakeFurnace furnace = furnace("furnace", new BlockPos(5, SignatureBench.Y, 0));

    pulse();

    assertThat(furnace.cookTime()).isZero();
  }

  @Test
  void theSpeedStopsTwoMinutesAfterTheOwnersLastAction() {
    learn(3);
    Clock clock = new Clock();
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    ready();
    FakeFurnace furnace = furnace("furnace", new BlockPos(5, SignatureBench.Y, 0));
    act();
    clock.advance(IDLE + 1L);
    bench.player.moveTo(new Loc(bench.world, 3D, SignatureBench.Y, 3D));

    pulse();

    assertThat(furnace.cookTime()).isZero();
  }

  @Test
  void anOwnerWhoActedASecondAgoKeepsTheSpeed() {
    learn(3);
    Clock clock = new Clock();
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    ready();
    FakeFurnace furnace = furnace("furnace", new BlockPos(5, SignatureBench.Y, 0));
    act();
    clock.advance(1000L);

    pulse();

    assertThat(furnace.cookTime()).isGreaterThanOrEqualTo(60);
  }

  @Test
  void anOwnerBeyondRangeKeepsNothingRunning() {
    learn(3);
    ready();
    FakeFurnace furnace = furnace("furnace", new BlockPos(5, SignatureBench.Y, 0));
    handler(TickKeeper.class).getConfig().ownerRange = 1D;
    bench.player.moveTo(new Loc(bench.world, 40D, SignatureBench.Y, 0D));

    pulse();

    assertThat(furnace.cookTime()).isZero();
  }

  @Test
  void cropsItGrowsAreStampedSoHarvestPaysNoExperience() {
    learn(3);
    ready();
    List<BlockPos> bed = bed(3);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class)) {
      pulse();

      provenance.verify(() -> XpProvenance.recordBonemeal(any(BlockRef.class)), times(bed.size()));
    }
  }

  @Test
  void aFurnaceKeepsTheExperienceOfItsRecipe() {
    learn(3);
    ready();
    FakeFurnace furnace = furnace("furnace", new BlockPos(5, SignatureBench.Y, 0));
    int total = furnace.cookTimeTotal();

    pulse();

    assertThat(furnace.cookTimeTotal()).isEqualTo(total);
  }

  @Test
  void aStationAlreadyFasterUnderYourAccelerateAuraKeepsTheHigherSpeedOnly() {
    learn(1);
    ready();
    FakeFurnace furnace = furnace("furnace", new BlockPos(5, SignatureBench.Y, 0));
    ChronosAccelerate accelerate = mock(ChronosAccelerate.class);
    when(accelerate.isEnabled()).thenReturn(true);
    when(accelerate.speedAt(any(PlayerRef.class), any(BlockRef.class))).thenReturn(3D);

    try (MockedStatic<PairAbility> pairs = mockStatic(PairAbility.class, CALLS_REAL_METHODS)) {
      pairs.when(() -> PairAbility.owned(ChronosAccelerate.ID, ChronosAccelerate.class)).thenReturn(accelerate);
      pulse();
    }

    assertThat(furnace.cookTime()).isZero();
  }

  @Test
  void aStationSlowerUnderYourAccelerateAuraTakesTheKeepersSpeed() {
    learn(3);
    ready();
    FakeFurnace furnace = furnace("furnace", new BlockPos(5, SignatureBench.Y, 0));
    ChronosAccelerate accelerate = mock(ChronosAccelerate.class);
    when(accelerate.isEnabled()).thenReturn(true);
    when(accelerate.speedAt(any(PlayerRef.class), any(BlockRef.class))).thenReturn(3D);

    try (MockedStatic<PairAbility> pairs = mockStatic(PairAbility.class, CALLS_REAL_METHODS)) {
      pairs.when(() -> PairAbility.owned(ChronosAccelerate.ID, ChronosAccelerate.class)).thenReturn(accelerate);
      pulse();
    }

    assertThat(furnace.cookTime()).isGreaterThanOrEqualTo(60);
  }

  @Test
  void eachSpeedUpNodeShowsItsOwnCue() {
    learn(3);
    ready();
    furnace("furnace", new BlockPos(5, SignatureBench.Y, 0));
    List<AdaptEffectEvent> cues = watchCues();

    pulse();

    assertThat(named(cues, GolemancyDeclarations.CUE_TICK_KEEPER)).hasSize(1)
        .allSatisfy((AdaptEffectEvent cue) -> assertThat(cue.args().number("radius", 0D)).isEqualTo(AREA + 0.5D));
  }

  private GolemRig.Golem ready() {
    NodeIndex index = new NodeIndex();
    NodeKey key = new NodeKey(bench.world.uid(), 3, SignatureBench.Y - 1, 0, BlockFace.UP);
    long generation = index.beginLoad(bench.world.uid(), key.chunkKey());
    index.completeLoad(bench.world.uid(), key.chunkKey(), generation, Map.of(key,
        NodeRecord.builder(bench.player.uuid(), NodeType.HARVEST, BlockFace.UP).area(NodeCuboid.symmetric(AREA, AREA, AREA)).build()));
    rig.nodes(index);
    handler(TickKeeper.class).getConfig().ticksPerNodePerSecond = 1000;
    handler(TickKeeper.class).getConfig().cropChancePerSecond = 1D;
    act();
    return rig.golem(GolemBody.COPPER, GolemCoreType.HARVESTER, 3.5D, 0.5D);
  }

  private void act() {
    new ActivityClock.Watch().on(new PlayerChatEvent(bench.player, "hello", false));
  }

  private void pulse() {
    handler(TickKeeper.class).pulse(bench.player);
    bench.advance(2);
  }

  private List<BlockPos> bed(int span) {
    List<BlockPos> bed = new ArrayList<>();
    for (int x = 3 - span + 1; x <= 3 + span - 1; x++) {
      for (int z = -1; z <= 1; z++) {
        BlockPos crop = new BlockPos(x, SignatureBench.Y, z);
        bench.world.set(crop, new FakeBlockState(Id.minecraft("wheat"), Map.of("age", "0")));
        bed.add(crop);
      }
    }
    return bed;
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

  /** A wall clock that only moves when told to. */
  private static final class Clock implements AdaptClock {
    private long millis = System.currentTimeMillis();

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
