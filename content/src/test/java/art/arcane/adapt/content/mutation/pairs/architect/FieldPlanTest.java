package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Herbalism, first ability: Field Plan registers a chalked field and Harvest Moon then reaps all of it. */
class FieldPlanTest {
  private static final int Y = SignatureBench.Y;
  private static final Id FARMLAND = Id.minecraft("farmland");
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final Id WATER = Id.minecraft("water");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private FieldPlan plan;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "herbalism", SkillHerbalism.class);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    rig.bench.player.teleport(new Loc(rig.bench.world, 0.5D, Y, 0.5D, 0F, 0F), null);
    rig.bench.player.holding(FakeItem.tool("iron_hoe", 250));
    rig.bench.player.setSneaking(true);
    rig.bench.world.drops(Id.minecraft("wheat"), List.of(new FakeItem(Id.minecraft("wheat"), 1), new FakeItem(Id.minecraft("wheat_seeds"), 2)));
    for (int x = -2; x <= 70; x++) {
      for (int z = -2; z <= 120; z++) {
        rig.block(x, Y - 1, z, "grass_block");
      }
    }
    seeds(400);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(WorldDataPort.class);
    rig.close();
  }

  private void seeds(int count) {
    FakeItem seeds = FakeItem.of("wheat_seeds");
    seeds.setAmount(count);
    rig.bench.player.inventory().setItem(1, seeds);
    rig.bench.player.inventory().setItem(2, FakeItem.of("water_bucket"));
  }

  private FieldPlan learn(int level) {
    plan = rig.learn(AbilitySlot.FIRST, level, FieldPlan.class);
    rig.bench.upgrade("herbalism", HarvestMoon.class, 1);
    return plan;
  }

  private void guide(int x1, int z1, int x2, int z2) {
    ItemRef wand = ChalkWandItem.create(ChalkWandItem.Mode.CUBE);
    ChalkWandItem.writePlan(wand, new ChalkWandItem.Plan(rig.bench.world.uid(),
        List.of(new ChalkWandItem.Point(x1, Y - 1, z1), new ChalkWandItem.Point(x2, Y - 1, z2)), ChalkWandItem.Plane.XZ));
    rig.bench.player.inventory().setItem(8, wand);
  }

  private void circle(int cx, int cz, int radius) {
    ItemRef wand = ChalkWandItem.create(ChalkWandItem.Mode.CIRCLE);
    ChalkWandItem.writePlan(wand, new ChalkWandItem.Plan(rig.bench.world.uid(),
        List.of(new ChalkWandItem.Point(cx, Y - 1, cz), new ChalkWandItem.Point(cx + radius, Y - 1, cz)), ChalkWandItem.Plane.XZ));
    rig.bench.player.inventory().setItem(8, wand);
  }

  private void stroke(int x, int z) {
    BlockRef ground = rig.bench.world.blockAt(x, Y - 1, z);
    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        rig.bench.player.inventory().mainHand(), ground, BlockFace.UP, ground.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));
    rig.bench.advance(60);
  }

  private void swing(int x, int z) {
    BlockRef crop = rig.bench.world.blockAt(x, Y, z);
    rig.bench.player.setCooldown(Id.minecraft("iron_hoe"), 0);
    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        rig.bench.player.inventory().mainHand(), crop, BlockFace.UP, crop.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));
    rig.bench.advance(40);
  }

  private void ripen(int fromX, int toX, int fromZ, int toZ) {
    for (int x = fromX; x <= toX; x++) {
      for (int z = fromZ; z <= toZ; z++) {
        rig.bench.world.set(new BlockPos(x, Y, z), FakeBlockState.of("wheat").with("age", "7"));
      }
    }
  }

  private double xp() {
    return rig.bench.profile.getData().getSkillLine("herbalism").getXp();
  }

  private Protector refusing(ProtectionCheck refused, int x, int y, int z) {
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != refused || location.blockX() != x || location.blockY() != y || location.blockZ() != z;
      }
    };
    AdaptApi.protection().register(claim);
    return claim;
  }

  @Test
  void registeringTillsWatersAndSowsTheGuide() {
    learn(1);
    guide(1, 1, 19, 19);

    stroke(4, 4);

    assertThat(rig.bench.world.blockAt(3, Y - 1, 3).type()).isEqualTo(FARMLAND);
    assertThat(rig.bench.world.blockAt(3, Y, 3).type()).isEqualTo(WHEAT);
    assertThat(rig.bench.world.blockAt(5, Y - 1, 5).type()).isEqualTo(WATER);
    assertThat(rig.bench.world.blockAt(14, Y - 1, 14).type()).isEqualTo(WATER);
    assertThat(rig.bench.world.blockAt(20, Y - 1, 20).type()).isEqualTo(Id.minecraft("grass_block"));
    assertThat(rig.bench.count(Id.minecraft("wheat_seeds"))).isLessThan(400);
  }

  @Test
  void aCircleGuideTillsOnlyItsDisc() {
    learn(1);
    circle(10, 10, 4);

    stroke(10, 10);

    assertThat(rig.bench.world.blockAt(10, Y - 1, 12).type()).isEqualTo(FARMLAND);
    assertThat(rig.bench.world.blockAt(14, Y - 1, 14).type()).isEqualTo(Id.minecraft("grass_block"));
  }

  @Test
  void claimedPlotsAreSkipped() {
    learn(1);
    guide(1, 1, 9, 9);
    Protector claim = refusing(ProtectionCheck.BLOCK_PLACE, 3, Y - 1, 3);
    try {
      stroke(4, 4);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(rig.bench.world.blockAt(3, Y - 1, 3).type()).isEqualTo(Id.minecraft("grass_block"));
    assertThat(rig.bench.world.blockAt(3, Y, 3).isAir()).isTrue();
    assertThat(rig.bench.world.blockAt(2, Y - 1, 2).type()).isEqualTo(FARMLAND);
  }

  @Test
  void withoutAGuideOrASneakNothingHappens() {
    learn(1);
    stroke(4, 4);
    assertThat(rig.bench.world.blockAt(4, Y - 1, 4).type()).isEqualTo(Id.minecraft("grass_block"));

    guide(1, 1, 9, 9);
    rig.bench.player.setSneaking(false);
    stroke(4, 4);
    assertThat(rig.bench.world.blockAt(4, Y - 1, 4).type()).isEqualTo(Id.minecraft("grass_block"));
  }

  @Test
  void aHarvestMoonSwingInAFieldReapsEveryRipeCropInIt() {
    learn(1);
    guide(1, 1, 60, 3);
    stroke(4, 2);
    ripen(1, 60, 1, 3);

    swing(4, 2);

    int left = 0;
    for (int x = 1; x <= 60; x++) {
      for (int z = 1; z <= 3; z++) {
        BlockRef crop = rig.bench.world.blockAt(x, Y, z);
        left += crop.state().age() == 7 ? 1 : 0;
      }
    }
    assertThat(left).isZero();
    assertThat(rig.bench.world.blockAt(60, Y, 3).type()).isEqualTo(WHEAT);
    assertThat(rig.bench.world.blockAt(60, Y, 3).state().age()).isZero();
    assertThat(rig.bench.count(Id.minecraft("wheat"))).isGreaterThan(100);
  }

  @Test
  void trampledFarmlandIsTilledAgainOnHarvest() {
    learn(1);
    guide(1, 1, 30, 3);
    stroke(4, 2);
    rig.bench.world.set(new BlockPos(25, Y - 1, 2), FakeBlockState.of("dirt"));
    rig.bench.world.set(new BlockPos(25, Y, 2), FakeBlockState.of("air"));
    ripen(4, 4, 2, 2);

    swing(4, 2);

    assertThat(rig.bench.world.blockAt(25, Y - 1, 2).type()).isEqualTo(FARMLAND);
  }

  @Test
  void waterThatWasLostIsSetAgainOnHarvest() {
    learn(1);
    guide(1, 1, 19, 19);
    stroke(4, 4);
    for (int[] spot : new int[][]{{5, 5}, {14, 5}, {5, 14}, {14, 14}}) {
      rig.bench.world.set(new BlockPos(spot[0], Y - 1, spot[1]), FakeBlockState.of("air"));
    }
    ripen(4, 4, 4, 4);

    swing(4, 4);

    assertThat(rig.bench.world.blockAt(5, Y - 1, 5).type()).isEqualTo(WATER);
  }

  @Test
  void cropsPastHarvestMoonsOwnPayNoExperience() {
    learn(1);
    guide(1, 1, 60, 3);
    stroke(4, 2);
    ripen(4, 4, 2, 2);
    double before = xp();
    swing(4, 2);
    double single = xp() - before;

    ripen(5, 5, 2, 2);
    ripen(50, 60, 1, 3);
    before = xp();
    swing(5, 2);
    double withFarCrops = xp() - before;

    assertThat(withFarCrops).isLessThanOrEqualTo(single + 0.0001D);
    assertThat(rig.bench.world.blockAt(60, Y, 3).state().age()).isZero();
  }

  @Test
  void aFirstLevelFieldStopsAtItsPlotCapAndKeepsTwoFields() {
    learn(1);
    guide(1, 1, 30, 30);
    stroke(4, 4);
    assertThat(tilled(1, 30, 1, 30)).isGreaterThan(350).isLessThanOrEqualTo(plan.getConfig().plotsByLevel[0]);

    for (int index = 0; index < 3; index++) {
      guide(1, 32 + (index * 10), 9, 38 + (index * 10));
      stroke(5, 34 + (index * 10));
    }
    assertThat(plan.fieldsKept(rig.bench.player)).isEqualTo(plan.getConfig().fieldsByLevel[0]);
  }

  @Test
  void aThirdLevelFieldCoversTheWholeGuideAndKeepsFourFields() {
    learn(3);
    guide(1, 1, 30, 30);
    stroke(4, 4);
    assertThat(tilled(1, 30, 1, 30)).isGreaterThan(plan.getConfig().plotsByLevel[0]);

    for (int index = 0; index < 5; index++) {
      guide(1, 32 + (index * 10), 9, 38 + (index * 10));
      stroke(5, 34 + (index * 10));
    }
    assertThat(plan.fieldsKept(rig.bench.player)).isEqualTo(plan.getConfig().fieldsByLevel[2]);
  }

  private int tilled(int x1, int x2, int z1, int z2) {
    int count = 0;
    for (int x = x1; x <= x2; x++) {
      for (int z = z1; z <= z2; z++) {
        count += FARMLAND.equals(rig.bench.world.blockAt(x, Y - 1, z).type()) ? 1 : 0;
      }
    }
    return count;
  }
}
