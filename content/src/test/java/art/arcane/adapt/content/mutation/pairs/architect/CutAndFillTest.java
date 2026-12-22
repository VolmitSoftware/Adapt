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
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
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
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Excavation, second ability: Cut and Fill grades the ground inside a chalk guide to its level. */
class CutAndFillTest {
  private static final int Y = 61;
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id GRAVEL = Id.minecraft("gravel");
  private static final Id SAND = Id.minecraft("sand");
  private static final Id WATER = Id.minecraft("water");

  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "excavation", SkillExcavation.class);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    rig.bench.player.teleport(new Loc(rig.bench.world, 3.5D, Y + 1, 3.5D, 0F, 0F), null);
    rig.bench.player.holding(FakeItem.tool("iron_shovel", 250));
    rig.bench.player.setSneaking(true);
    pad(7);
    guide(7);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(WorldDataPort.class);
    rig.close();
  }

  /** A flat dirt pad from 0 to {@code size} with its surface at the level, on stone. */
  private void pad(int size) {
    for (int x = 0; x <= size; x++) {
      for (int z = 0; z <= size; z++) {
        rig.block(x, Y - 3, z, "stone");
        for (int y = Y - 2; y <= Y; y++) {
          rig.block(x, y, z, "dirt");
        }
      }
    }
  }

  private void guide(int size) {
    ItemRef wand = ChalkWandItem.create(ChalkWandItem.Mode.CUBE);
    ChalkWandItem.writePlan(wand, new ChalkWandItem.Plan(rig.bench.world.uid(),
        List.of(new ChalkWandItem.Point(0, Y, 0), new ChalkWandItem.Point(size, Y + 3, size)), ChalkWandItem.Plane.XZ));
    rig.bench.player.inventory().setItem(8, wand);
  }

  private CutAndFill learn(int level) {
    return rig.learn(AbilitySlot.SECOND, level, CutAndFill.class);
  }

  private PlayerInteractEvent grade() {
    PlayerInteractEvent e = rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.RIGHT_CLICK_BLOCK,
        Hand.MAIN_HAND, rig.bench.player.inventory().mainHand(), rig.bench.world.blockAt(3, Y, 3), BlockFace.UP, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
    rig.bench.advance(60);
    return e;
  }

  private void hump(String type) {
    for (int x = 0; x <= 1; x++) {
      for (int z = 0; z <= 1; z++) {
        rig.block(x, Y + 1, z, type);
        rig.block(x, Y + 2, z, type);
      }
    }
  }

  /** Clears a two deep dip at x 6 to 7, z 0 to 1. */
  private void dip() {
    for (int x = 6; x <= 7; x++) {
      for (int z = 0; z <= 1; z++) {
        rig.block(x, Y, z, "air");
        rig.block(x, Y - 1, z, "air");
      }
    }
  }

  private Id at(int x, int y, int z) {
    return rig.bench.world.blockAt(x, y, z).type();
  }

  private Protector refusing(ProtectionCheck refused, int x, int y, int z) {
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claims-" + refused.name().toLowerCase(Locale.ROOT);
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
  void theGuidesLowestFaceSetsTheFinishedLevel() {
    learn(1);
    hump("dirt");
    dip();

    PlayerInteractEvent e = grade();

    assertThat(e.isCancelled()).isTrue();
    assertThat(at(0, Y + 1, 0)).isEqualTo(Id.minecraft("air"));
    assertThat(at(1, Y + 2, 1)).isEqualTo(Id.minecraft("air"));
    assertThat(at(0, Y, 0)).isEqualTo(DIRT);
    assertThat(at(6, Y, 0)).isEqualTo(DIRT);
    assertThat(at(7, Y - 1, 1)).isEqualTo(DIRT);
  }

  @Test
  void onlySoftNaturalBlocksAreCut() {
    learn(1);
    rig.block(2, Y + 1, 2, "stone");
    BlockRef placed = rig.block(3, Y + 1, 5, "dirt");
    XpProvenance.recordPlacement(placed, rig.bench.player);
    rig.block(4, Y + 1, 5, "dirt");

    grade();

    assertThat(at(2, Y + 1, 2)).isEqualTo(Id.minecraft("stone"));
    assertThat(at(3, Y + 1, 5)).isEqualTo(DIRT);
    assertThat(at(4, Y + 1, 5)).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void theFillUsesTheCutSoilFirst() {
    learn(1);
    rig.bench.player.inventory().setItem(3, new FakeItem(SAND, 32));
    hump("gravel");
    dip();

    grade();

    assertThat(at(6, Y, 0)).isEqualTo(GRAVEL);
    assertThat(at(7, Y - 1, 1)).isEqualTo(GRAVEL);
    assertThat(rig.bench.count(SAND)).isEqualTo(32);
  }

  @Test
  void claimedCellsAreNeitherCutNorFilled() {
    learn(1);
    hump("dirt");
    dip();
    Protector noBreak = refusing(ProtectionCheck.BLOCK_BREAK, 0, Y + 2, 0);
    Protector noPlace = refusing(ProtectionCheck.BLOCK_PLACE, 6, Y, 0);
    try {
      grade();
    } finally {
      AdaptApi.protection().unregister(noBreak);
      AdaptApi.protection().unregister(noPlace);
    }

    assertThat(at(0, Y + 2, 0)).isEqualTo(DIRT);
    assertThat(at(1, Y + 2, 1)).isEqualTo(Id.minecraft("air"));
    assertThat(at(6, Y, 0)).isEqualTo(Id.minecraft("air"));
    assertThat(at(7, Y, 1)).isEqualTo(DIRT);
  }

  @Test
  void pouredWaterIsNeverFilled() {
    learn(1);
    rig.bench.player.inventory().setItem(3, new FakeItem(DIRT, 8));
    rig.block(6, Y, 6, "water");
    BlockRef poured = rig.block(7, Y, 7, "water");
    XpProvenance.recordPlacement(poured, rig.bench.player);

    grade();

    assertThat(at(6, Y, 6)).isEqualTo(DIRT);
    assertThat(at(7, Y, 7)).isEqualTo(WATER);
  }

  @Test
  void aFirstLevelGradeChangesAtMost256Blocks() {
    pad(19);
    guide(19);
    for (int x = 0; x <= 19; x++) {
      for (int z = 0; z <= 19; z++) {
        rig.block(x, Y, z, "air");
      }
    }
    carryDirt();
    learn(1);

    grade();

    assertThat(filled(19)).isEqualTo(256);
  }

  @Test
  void theSecondLevelGradesTheWholePad() {
    pad(19);
    guide(19);
    for (int x = 0; x <= 19; x++) {
      for (int z = 0; z <= 19; z++) {
        rig.block(x, Y, z, "air");
      }
    }
    carryDirt();
    learn(2);

    grade();

    assertThat(filled(19)).isEqualTo(400);
  }

  private void carryDirt() {
    for (int slot = 1; slot <= 7; slot++) {
      rig.bench.player.inventory().setItem(slot, new FakeItem(DIRT, 64));
    }
  }

  private int filled(int size) {
    int filled = 0;
    for (int x = 0; x <= size; x++) {
      for (int z = 0; z <= size; z++) {
        filled += at(x, Y, z).equals(DIRT) ? 1 : 0;
      }
    }
    return filled;
  }

  @Test
  void aSecondGradeWaitsForTheCooldown() {
    CutAndFill grading = learn(1);
    hump("dirt");

    grade();
    assertThat(rig.bench.ready(grading)).isFalse();
    rig.block(4, Y + 1, 4, "dirt");
    grade();

    assertThat(at(4, Y + 1, 4)).isEqualTo(DIRT);
  }

  @Test
  void withoutAGuideTheClickDoesNothing() {
    learn(1);
    rig.bench.player.inventory().clear(8);
    hump("dirt");

    PlayerInteractEvent e = grade();

    assertThat(e.isCancelled()).isFalse();
    assertThat(at(0, Y + 1, 0)).isEqualTo(DIRT);
  }
}
