package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Architect, first ability: every Earthshaker bore comes out finished with cobblestone. */
class TunnelBuilderTest {
  private static final Id COBBLE = Id.minecraft("cobblestone");
  private static final Id BRICKS = Id.minecraft("stone_bricks");
  private static final Id STONE = Id.minecraft("stone");
  private static final Id STAIRS = Id.minecraft("cobblestone_stairs");
  private static final Id LAVA = Id.minecraft("lava");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillArchitect.class));
    bench.player.holding(FakeItem.tool("diamond_pickaxe", 1561));
    bench.player.setSneaking(true);
    bench.player.inventory().setItem(20, new FakeItem(COBBLE, 64));
    rock(2);
    rock(3);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private TunnelBuilder learn(int level) {
    bench.signature("pickaxe", "architect", level);
    bench.upgrade("pickaxe", Earthshaker.class, 1);
    return bench.handler("pickaxe", "architect", TunnelBuilder.class);
  }

  @Test
  void level1FillsFloorGapsAndCapsFluid() {
    learn(1);
    openFloor(2);
    bench.world.set(1, 58, 2, "lava");

    bore(2);

    assertThat(floor(2)).allMatch((BlockRef cell) -> cell.type().equals(COBBLE));
    assertThat(carried(COBBLE)).isEqualTo(61);
  }

  @Test
  void level1LeavesWallAndCeilingOpeningsAlone() {
    learn(1);
    bench.world.set(-2, 60, 2, "air");
    bench.world.set(0, 62, 2, "air");

    bore(2);

    assertThat(bench.world.blockAt(-2, 60, 2).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 62, 2).isAir()).isTrue();
    assertThat(carried(COBBLE)).isEqualTo(64);
  }

  @Test
  void level2SealsOpeningsInTheWallsAndCeiling() {
    learn(2);
    bench.world.set(-2, 60, 2, "air");
    bench.world.set(2, 59, 2, "water");
    bench.world.set(0, 62, 2, "air");

    bore(2);

    assertThat(bench.world.blockAt(-2, 60, 2).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(2, 59, 2).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(0, 62, 2).type()).isEqualTo(COBBLE);
    assertThat(carried(COBBLE)).isEqualTo(61);
  }

  @Test
  void level3CutsStairsIntoASlopedBore() {
    learn(3);
    look(-30F);

    bore(2);

    for (int x = -1; x <= 1; x++) {
      assertThat(bench.world.blockAt(x, 59, 2).type()).isEqualTo(STAIRS);
    }
    assertThat(carried(COBBLE)).isEqualTo(61);
  }

  @Test
  void aLevelBoreAndAHigherStairLevelCutNoStairs() {
    learn(3);
    bore(2);
    assertThat(bench.world.blockAt(0, 59, 2).isAir()).isTrue();
    rock(4);
    look(-30F);
    bench.handler("pickaxe", "architect", TunnelBuilder.class).getConfig().stairLevel = 4;

    bore(4);

    assertThat(bench.world.blockAt(0, 59, 4).isAir()).isTrue();
  }

  @Test
  void aBoreStopsAtThePlacementLimit() {
    TunnelBuilder builder = learn(3);
    builder.getConfig().placementsPerBore = 5;
    openFloor(2);
    bench.world.set(-2, 60, 2, "air");
    bench.world.set(-2, 61, 2, "air");
    bench.world.set(0, 62, 2, "air");

    bore(2);

    assertThat(carried(COBBLE)).isEqualTo(59);
  }

  @Test
  void eachPlacementTakesExactlyOneCobble() {
    learn(2);
    bench.world.set(-2, 60, 2, "air");

    bore(2);

    assertThat(carried(COBBLE)).isEqualTo(63);
  }

  @Test
  void aClaimRefusesEveryPlacement() {
    learn(2);
    openFloor(2);
    Protector deny = new DenyPlacing();
    AdaptApi.protection().register(deny);
    try {
      bore(2);
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(floor(2)).allMatch((BlockRef cell) -> cell.isAir());
    assertThat(carried(COBBLE)).isEqualTo(64);
  }

  @Test
  void solidBlocksAreNeverReplaced() {
    learn(2);

    bore(2);

    assertThat(floor(2)).allMatch((BlockRef cell) -> cell.type().equals(STONE));
    assertThat(bench.world.blockAt(-2, 60, 2).type()).isEqualTo(STONE);
    assertThat(carried(COBBLE)).isEqualTo(64);
  }

  @Test
  void aChasmDeeperThanThreeIsLeftToSpanwork() {
    learn(1);
    for (int y = 50; y <= 58; y++) {
      for (int x = -1; x <= 1; x++) {
        bench.world.set(x, y, 2, "air");
      }
    }

    bore(2);

    assertThat(floor(2)).allMatch((BlockRef cell) -> cell.isAir());
  }

  @Test
  void theOffHandBlockStillLinesTheWalls() {
    learn(2);
    bench.player.inventory().setOffHand(new FakeItem(BRICKS, 32));

    bore(2);

    assertThat(bench.world.blockAt(-2, 60, 2).type()).isEqualTo(BRICKS);
    assertThat(bench.world.blockAt(2, 60, 2).type()).isEqualTo(BRICKS);
    assertThat(bench.world.blockAt(0, 62, 2).type()).isEqualTo(STONE);
  }

  @Test
  void nothingBuildsWithoutTheLearnedAbility() {
    bench.kit.mutate("pickaxe", "architect");
    bench.upgrade("pickaxe", Earthshaker.class, 1);
    openFloor(2);

    bore(2);

    assertThat(floor(2)).allMatch((BlockRef cell) -> cell.isAir());
  }

  @Test
  void aPlacedBlockSendsItsOwnCue() {
    learn(1);
    openFloor(2);
    List<AdaptEffectEvent> cues = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_TUNNEL_BUILDER);

    bore(2);

    assertThat(cues).hasSize(3);
  }

  private void look(float pitch) {
    Loc at = bench.player.location();
    bench.player.teleport(new Loc(bench.world, at.x(), at.y(), at.z(), at.yaw(), pitch), TeleportCause.PLUGIN);
  }

  private int carried(Id type) {
    int count = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }

  private void rock(int z) {
    for (int x = -3; x <= 3; x++) {
      for (int y = 57; y <= 63; y++) {
        bench.world.set(x, y, z, "stone");
      }
    }
  }

  /** Opens the floor row under the face at {@code z}, with rock below. */
  private void openFloor(int z) {
    for (int x = -1; x <= 1; x++) {
      bench.world.set(x, 58, z, "air");
    }
  }

  private void bore(int z) {
    BlockRef origin = bench.world.blockAt(0, 60, z);
    bench.breakBlock(origin);
    origin.setType(Id.minecraft("air"), false);
    bench.advance(14);
  }

  private List<BlockRef> floor(int z) {
    return List.of(bench.world.blockAt(-1, 58, z), bench.world.blockAt(0, 58, z), bench.world.blockAt(1, 58, z));
  }

  /** Refuses block placement everywhere. */
  private static final class DenyPlacing implements Protector {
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
      return check != ProtectionCheck.BLOCK_PLACE;
    }
  }
}
