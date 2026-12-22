package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Excavation, first ability: Spoil Line lays shovelled soil into the chalk guide. */
class SpoilLineTest {
  private static final int Y = 61;
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "excavation", SkillExcavation.class);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    rig.bench.player.teleport(new Loc(rig.bench.world, 0.5D, Y, 0.5D, 0F, 0F), null);
    rig.bench.player.holding(FakeItem.tool("iron_shovel", 250));
    guide(5, 9);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(WorldDataPort.class);
    rig.close();
  }

  private void guide(int fromX, int toX) {
    ItemRef wand = ChalkWandItem.create(ChalkWandItem.Mode.CUBE);
    ChalkWandItem.writePlan(wand, new ChalkWandItem.Plan(rig.bench.world.uid(),
        List.of(new ChalkWandItem.Point(fromX, Y, 0), new ChalkWandItem.Point(toX, Y, 2)), ChalkWandItem.Plane.XZ));
    rig.bench.player.inventory().setItem(8, wand);
  }

  private void learn(int level) {
    rig.learn(AbilitySlot.FIRST, level, SpoilLine.class);
  }

  private BlockRef dig(int x, int z, String type) {
    BlockRef block = rig.block(x, Y, z, type);
    rig.bench.platform.protection().attemptBreak(rig.bench.player, block);
    rig.bench.advance(20);
    return block;
  }

  /** The guide's blocks of {@code type} in the box around x {@code fromX} to {@code toX}. */
  private List<BlockRef> laid(int fromX, int toX, Id type) {
    List<BlockRef> found = new ArrayList<>();
    for (int x = fromX; x <= toX; x++) {
      for (int y = Y; y <= Y + 6; y++) {
        for (int z = 0; z <= 2; z++) {
          BlockRef block = rig.bench.world.blockAt(x, y, z);
          if (block.type().equals(type)) {
            found.add(block);
          }
        }
      }
    }
    return found;
  }

  private int onGround(Id type) {
    return rig.bench.count(type);
  }

  private int carried(Id type) {
    int count = 0;
    for (ItemRef item : rig.bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }

  private Protector refusingPlaceAt(int column) {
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
        return check != ProtectionCheck.BLOCK_PLACE || location.blockX() != column;
      }
    };
    AdaptApi.protection().register(claim);
    return claim;
  }

  @Test
  void dugDirtIsLaidIntoTheNextGuideCellInsteadOfDropping() {
    learn(1);

    dig(0, 4, "dirt");

    assertThat(laid(5, 9, DIRT)).hasSize(1);
    assertThat(rig.bench.count(DIRT)).isZero();
    assertThat(rig.bench.profile.getData().getStat("architect.spoil-line.laid")).isEqualTo(1D);
  }

  @Test
  void clayBallsAndFlintGoToTheInventoryAndLayNothing() {
    learn(1);
    // The test items count everything without a durability as a block; real clay balls and flint place nothing.
    rig.bench.platform.items().durability("clay_ball", 1).durability("flint", 1);
    rig.bench.world.drops(Id.minecraft("clay"), List.of(new FakeItem(Id.minecraft("clay_ball"), 4)));
    rig.bench.world.drops(Id.minecraft("gravel"), List.of(new FakeItem(Id.minecraft("flint"), 1)));

    dig(0, 4, "clay");
    dig(0, 5, "gravel");

    assertThat(laid(5, 9, Id.minecraft("clay"))).isEmpty();
    assertThat(laid(5, 9, Id.minecraft("gravel"))).isEmpty();
    assertThat(carried(Id.minecraft("clay_ball"))).isEqualTo(4);
    assertThat(carried(Id.minecraft("flint"))).isEqualTo(1);
  }

  @Test
  void aFullGuideLetsDigsDropAsNormal() {
    learn(1);
    for (int x = 5; x <= 9; x++) {
      for (int y = Y; y <= Y + 6; y++) {
        for (int z = 0; z <= 2; z++) {
          rig.block(x, y, z, "stone");
        }
      }
    }

    dig(0, 4, "dirt");

    assertThat(laid(5, 9, DIRT)).isEmpty();
    assertThat(onGround(DIRT)).isEqualTo(1);
  }

  @Test
  void laidSoilPaysNoExcavationXpAndDropsWhenDugAgain() {
    learn(1);
    dig(0, 4, "dirt");
    BlockRef laid = laid(5, 9, DIRT).getFirst();
    assertThat(XpProvenance.isPlayerPlaced(laid)).isTrue();
    double xp = rig.bench.profile.getData().getSkillLine("excavation").getXp();

    rig.bench.platform.protection().attemptBreak(rig.bench.player, laid);
    rig.bench.advance(20);

    assertThat(rig.bench.profile.getData().getSkillLine("excavation").getXp()).isEqualTo(xp);
    assertThat(onGround(DIRT)).isEqualTo(1);
    assertThat(laid(5, 9, DIRT)).isEmpty();
  }

  @Test
  void protectedCellsAreSkipped() {
    learn(1);
    Protector claim = refusingPlaceAt(5);
    try {
      dig(0, 4, "dirt");
      dig(0, 5, "dirt");
      dig(0, 6, "dirt");
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    List<BlockRef> laid = laid(5, 9, DIRT);
    assertThat(laid).hasSize(3);
    assertThat(laid).noneMatch((BlockRef block) -> block.x() == 5);
  }

  @Test
  void aGuideBeyondTheFirstLevelRangeIsNotFed() {
    guide(80, 84);
    learn(1);

    dig(0, 4, "dirt");

    assertThat(laid(80, 84, DIRT)).isEmpty();
    assertThat(onGround(DIRT)).isEqualTo(1);
  }

  @Test
  void theSecondLevelReachesTheSameGuide() {
    guide(80, 84);
    learn(2);

    dig(0, 4, "dirt");

    assertThat(laid(80, 84, DIRT)).hasSize(1);
    assertThat(onGround(DIRT)).isZero();
  }

  @Test
  void withoutAGuideDigsDropAsNormal() {
    learn(1);
    rig.bench.player.inventory().clear(8);

    dig(0, 4, "dirt");

    assertThat(laid(5, 9, DIRT)).isEmpty();
    assertThat(onGround(DIRT)).isEqualTo(1);
  }
}
