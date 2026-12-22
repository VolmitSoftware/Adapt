package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Herbalism, third ability: Greenhouse grows the crops of a glass-roofed room and reaps it in one stroke. */
class GreenhouseTest {
  private static final int Y = SignatureBench.Y;
  private static final Id WHEAT = Id.minecraft("wheat");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private OwnedWorld owned;
  private Greenhouse house;
  private Clock clock;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "herbalism", SkillHerbalism.class);
    owned = new OwnedWorld();
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(rig.bench.adapt.core(), "systemClock", clock);
    rig.bench.player.teleport(new Loc(rig.bench.world, 11.5D, Y, 8.5D, 0F, 0F), null);
    rig.bench.world.drops(Id.minecraft("wheat"), List.of(new FakeItem(Id.minecraft("wheat"), 1), new FakeItem(Id.minecraft("wheat_seeds"), 2)));
  }

  @AfterEach
  void stop() {
    owned.close();
    rig.close();
  }

  private void own(int x, int y, int z, String type) {
    rig.bench.world.set(new BlockPos(x, y, z), FakeBlockState.of(type));
    owned.own(rig.bench.world.blockAt(x, y, z), rig.bench.player);
  }

  /** A 3 wide, 3 deep, 4 high room of owned stone with a farmland floor and a glass roof, and a gap-holed upper floor. */
  private void room(String roof, boolean mine) {
    for (int x = 9; x <= 13; x++) {
      for (int z = 9; z <= 13; z++) {
        for (int y = Y - 1; y <= Y + 4; y++) {
          boolean inside = x >= 10 && x <= 12 && z >= 10 && z <= 12 && y >= Y && y <= Y + 3;
          boolean floor = y == Y - 1 && x >= 10 && x <= 12 && z >= 10 && z <= 12;
          boolean top = y == Y + 4;
          boolean wall = x == 9 || x == 13 || z == 9 || z == 13;
          if (inside) {
            continue;
          }
          if (floor) {
            place(x, y, z, "farmland", mine);
          } else if (top && !wall) {
            place(x, y, z, roof, mine);
          } else if (!top && wall || y == Y - 1) {
            place(x, y, z, "stone", mine);
          }
        }
      }
    }
    for (int x = 10; x <= 12; x++) {
      for (int z = 10; z <= 11; z++) {
        place(x, Y + 1, z, "farmland", mine);
      }
    }
  }

  private void place(int x, int y, int z, String type, boolean mine) {
    if (mine) {
      own(x, y, z, type);
    } else {
      rig.bench.world.set(new BlockPos(x, y, z), FakeBlockState.of(type));
    }
  }

  private void crop(int x, int y, int z, String type, int age) {
    rig.bench.world.set(new BlockPos(x, y, z), FakeBlockState.of(type).with("age", Integer.toString(age)));
  }

  /** Plants the first seed by hand, as a player does, which registers the room. */
  private void register(int level) {
    house = rig.learn(AbilitySlot.THIRD, level, Greenhouse.class);
    rig.place(11, Y, 12, "wheat");
    crop(11, Y, 12, "wheat", 0);
    rig.bench.advance(40);
  }

  private List<BlockRef> lowerFloor() {
    List<BlockRef> crops = new ArrayList<>();
    for (int x = 10; x <= 12; x++) {
      for (int z = 10; z <= 12; z++) {
        crops.add(rig.bench.world.blockAt(x, Y, z));
      }
    }
    return crops;
  }

  private void plantLower(int age) {
    for (BlockRef block : lowerFloor()) {
      crop(block.x(), Y, block.z(), "wheat", age);
    }
  }

  private double xp() {
    return rig.bench.profile.getData().getSkillLine("herbalism").getXp();
  }

  @Test
  void aGlassRoofedRoomYouBuiltRegistersWhenYouPlantInIt() {
    room("glass", true);
    register(1);

    assertThat(house.kept(rig.bench.player)).isEqualTo(1);
  }

  @Test
  void aRoomWithoutAGlassRoofOrYourBlocksIsNotAGreenhouse() {
    room("stone", true);
    register(1);
    assertThat(house.kept(rig.bench.player)).isZero();
  }

  @Test
  void aRoomYouDidNotBuildIsNotAGreenhouse() {
    room("glass", false);
    register(1);
    assertThat(house.kept(rig.bench.player)).isZero();
  }

  @Test
  void aRoomOverTheLevelsSizeIsRefused() {
    room("glass", true);
    house = rig.learn(AbilitySlot.THIRD, 1, Greenhouse.class);
    house.getConfig().sizeYByLevel = new int[]{2, 16, 24};
    rig.place(11, Y, 12, "wheat");
    rig.bench.advance(40);
    assertThat(house.kept(rig.bench.player)).isZero();
  }

  @Test
  void aPulseGrowsWheatInsideTheGreenhouse() {
    room("glass", true);
    register(1);
    plantLower(0);

    house.pulse(rig.bench.player);

    for (BlockRef block : lowerFloor()) {
      assertThat(block.state().age()).isEqualTo(1);
      assertThat(XpProvenance.isBonemealed(block)).isTrue();
    }
  }

  @Test
  void caneBambooCactusStemsAndSaplingsAreNeverPulsed() {
    room("glass", true);
    register(1);
    String[] never = {"sugar_cane", "bamboo", "cactus", "melon_stem", "pumpkin_stem", "oak_sapling"};
    for (int i = 0; i < never.length; i++) {
      rig.bench.world.set(new BlockPos(10 + (i % 3), Y, 10 + (i / 3)), FakeBlockState.of("farmland"));
      crop(10 + (i % 3), Y, 10 + (i / 3), never[i], 0);
    }
    for (int pulse = 0; pulse < 6; pulse++) {
      house.pulse(rig.bench.player);
    }
    for (int i = 0; i < never.length; i++) {
      assertThat(rig.bench.world.blockAt(10 + (i % 3), Y, 10 + (i / 3)).state().age()).describedAs(never[i]).isZero();
    }
  }

  @Test
  void anIdleOwnerGrowsNothingAfterSixtySeconds() {
    room("glass", true);
    register(1);
    plantLower(0);
    house.pulse(rig.bench.player);
    plantLower(0);
    clock.advance(61_000L);

    house.pulse(rig.bench.player);

    for (BlockRef block : lowerFloor()) {
      assertThat(block.state().age()).isZero();
    }
  }

  @Test
  void nothingGrowsWhenTheOwnerIsFarAway() {
    room("glass", true);
    register(1);
    plantLower(0);
    rig.bench.player.teleport(new Loc(rig.bench.world, 200.5D, Y, 8.5D, 0F, 0F), null);

    house.pulse(rig.bench.player);

    for (BlockRef block : lowerFloor()) {
      assertThat(block.state().age()).isZero();
    }
  }

  @Test
  void pulsedCropsAreAdaptGrownAndPayNoHarvestExperienceOrBonuses() {
    room("glass", true);
    register(1);
    plantLower(0);
    BlockRef control = rig.block(5, Y, 5, "wheat");
    rig.bench.world.set(new BlockPos(5, Y, 5), FakeBlockState.of("wheat").with("age", "7"));
    for (int pulse = 0; pulse < 10; pulse++) {
      house.pulse(rig.bench.player);
    }
    BlockRef grown = rig.bench.world.blockAt(10, Y, 10);
    assertThat(grown.state().age()).isEqualTo(7);
    assertThat(Mutations.farmedHarvest(grown)).isTrue();
    assertThat(Mutations.farmed(grown)).isTrue();
    assertThat(Mutations.farmed(rig.bench.world.blockAt(5, Y, 5))).isFalse();
    rig.bench.player.holding(FakeItem.tool("iron_hoe", 250));
    double before = xp();

    rig.bench.breakBlock(grown);
    rig.bench.world.set(new BlockPos(10, Y, 10), FakeBlockState.of("air"));
    rig.bench.advance(10);

    assertThat(xp() - before).isLessThanOrEqualTo(0.0001D);
    assertThat(control.type()).isEqualTo(WHEAT);
  }

  @Test
  void oneHoeHarvestEmptiesEveryFloor() {
    room("glass", true);
    register(1);
    plantLower(7);
    for (int x = 10; x <= 12; x++) {
      for (int z = 10; z <= 11; z++) {
        crop(x, Y + 2, z, "wheat", 7);
      }
    }
    rig.bench.player.holding(FakeItem.tool("iron_hoe", 250));

    rig.bench.breakBlock(rig.bench.world.blockAt(11, Y, 11));
    rig.bench.world.set(new BlockPos(11, Y, 11), FakeBlockState.of("air"));
    rig.bench.advance(10);

    for (BlockRef block : lowerFloor()) {
      if (block.x() != 11 || block.z() != 11) {
        assertThat(block.state().age()).describedAs(block.pos().toString()).isZero();
      }
    }
    for (int x = 10; x <= 12; x++) {
      for (int z = 10; z <= 11; z++) {
        assertThat(rig.bench.world.blockAt(x, Y + 2, z).state().age()).isZero();
      }
    }
    assertThat(rig.bench.count(WHEAT)).isGreaterThan(5);
  }

  @Test
  void aHarvestStopsAtTheLevelsCap() {
    room("glass", true);
    register(1);
    house.getConfig().harvestCapByLevel = new int[]{4, 512, 1024};
    plantLower(7);
    rig.bench.player.holding(FakeItem.tool("iron_hoe", 250));

    rig.bench.breakBlock(rig.bench.world.blockAt(11, Y, 11));
    rig.bench.world.set(new BlockPos(11, Y, 11), FakeBlockState.of("air"));
    rig.bench.advance(10);

    int ripe = 0;
    for (BlockRef block : lowerFloor()) {
      ripe += block.state().age() == 7 ? 1 : 0;
    }
    assertThat(ripe).isEqualTo(4);
  }

  @Test
  void breakingTheRoofEndsTheGreenhouse() {
    room("glass", true);
    register(1);
    assertThat(house.kept(rig.bench.player)).isEqualTo(1);

    rig.bench.breakBlock(rig.bench.world.blockAt(11, Y + 4, 11));
    rig.bench.world.set(new BlockPos(11, Y + 4, 11), FakeBlockState.of("air"));
    house.pulse(rig.bench.player);
    rig.bench.advance(40);

    assertThat(house.kept(rig.bench.player)).isZero();
  }

  @Test
  void aThirdLevelGreenhouseGrowsMoreSpotsAndReapsMore() {
    house = rig.learn(AbilitySlot.THIRD, 3, Greenhouse.class);
    assertThat(house.getConfig().pulseSpotsByLevel[2]).isGreaterThan(house.getConfig().pulseSpotsByLevel[0]);
    assertThat(house.getConfig().harvestCapByLevel[2]).isGreaterThan(house.getConfig().harvestCapByLevel[0]);
    assertThat(house.getConfig().sizeXzByLevel[2]).isGreaterThan(house.getConfig().sizeXzByLevel[0]);
    assertThat(house.getConfig().greenhousesByLevel[2]).isGreaterThan(house.getConfig().greenhousesByLevel[0]);
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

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
