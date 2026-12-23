package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Enchanting leading Architect, third ability: Silken Erasure erases terrain with the Chalk Wand at a Silk Touch tool's speed. */
class SilkenErasureTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id GRASS = Id.minecraft("grass_block");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theWandErasesOneBlockAsItsSilkTouchDrop() {
    SilkenErasure erasure = learn(1);
    FakeItem pick = silkPick("iron_pickaxe");
    BlockRef grass = terrain(5, Y, 5, "grass_block");

    BlockBreakEvent event = bench.breakBlock(grass);

    assertThat(event.isCancelled()).isTrue();
    assertThat(grass.isAir()).isTrue();
    assertThat(bench.count(GRASS)).isEqualTo(1);
    assertThat(pick.damage()).isEqualTo(1);
    assertThat(erasure).isNotNull();
  }

  @Test
  void aLeftClickOnTerrainItErasesLeavesTheBreakToTheWand() {
    learn(1);
    silkPick("iron_pickaxe");
    BlockRef stone = terrain(5, Y, 5, "stone");
    BlockRef ore = terrain(7, Y, 5, "diamond_ore");

    assertThat(leftClick(stone).isCancelled()).isFalse();
    assertThat(leftClick(ore).isCancelled()).isTrue();

    bench.player.setSneaking(true);
    assertThat(leftClick(stone).isCancelled()).isTrue();
  }

  @Test
  void aLeftClickSetsAChalkPointAgainWithoutASilkTouchTool() {
    learn(1);
    BlockRef stone = terrain(5, Y, 5, "stone");

    assertThat(leftClick(stone).isCancelled()).isTrue();
  }

  @Test
  void theWandBreaksAtTheSilkToolsSpeedWithItsEfficiency() {
    SilkenErasure erasure = learn(1);
    silkPick("iron_pickaxe");
    BlockRef stone = terrain(5, Y, 5, "stone");

    double plain = erasure.speedFactor(bench.player, stone);
    bench.player.inventory().setItem(2, silkTool("diamond_pickaxe").enchant("efficiency", 3));
    double better = erasure.speedFactor(bench.player, stone);
    bench.adapt.post(new BlockDamageEvent(bench.player, stone, bench.player.inventory().mainHand(), false));
    double applied = AdaptAttributeService.get().value(bench.player, Attributes.BLOCK_BREAK_SPEED);

    assertThat(plain).isEqualTo(6D);
    assertThat(better).isEqualTo(8D + 10D);
    assertThat(Double.isNaN(applied) || applied > 1D).isTrue();
  }

  @Test
  void oresAreNeverErased() {
    learn(3);
    silkPick("iron_pickaxe");
    BlockRef ore = terrain(5, Y, 5, "diamond_ore");

    BlockBreakEvent event = bench.breakBlock(ore);

    assertThat(event.isCancelled()).isFalse();
    assertThat(ore.type()).isEqualTo(Id.minecraft("diamond_ore"));
  }

  @Test
  void blocksHarderThanTheCapAreRefused() {
    SilkenErasure erasure = learn(1);
    silkPick("iron_pickaxe");
    BlockRef hard = mock(BlockRef.class);
    when(hard.isAir()).thenReturn(false);
    when(hard.isLiquid()).thenReturn(false);
    when(hard.hardness()).thenReturn(50F);

    assertThat(erasure.erasable(bench.player, hard)).isFalse();
    assertThat(erasure.erasable(bench.player, mockUnbreakable())).isFalse();
  }

  @Test
  void aChestIsNeverErased() {
    learn(3);
    silkPick("iron_pickaxe");
    BlockRef chest = terrain(5, Y, 5, "chest");
    chest.data().set(art.arcane.adapt.platform.data.DataKey.adapt("held", art.arcane.adapt.platform.data.DataCodecs.STRING), "x");

    BlockBreakEvent event = bench.breakBlock(chest);

    assertThat(event.isCancelled()).isFalse();
    assertThat(chest.isAir()).isFalse();
  }

  @Test
  void theFaceGrowsWithTheLevel() {
    learn(2);
    silkPick("iron_pickaxe");
    BlockRef target = terrain(5, Y, 5, "stone");
    BlockRef above = terrain(5, Y + 1, 5, "stone");
    BlockRef side = terrain(6, Y, 5, "stone");

    bench.breakBlock(target);

    assertThat(target.isAir()).isTrue();
    assertThat(above.isAir()).isTrue();
    assertThat(side.isAir()).isFalse();
  }

  @Test
  void theTopLevelTakesAThreeByThreeFace() {
    learn(3);
    silkPick("iron_pickaxe");
    List<BlockRef> wall = wall();
    BlockRef beyond = terrain(7, Y, 5, "stone");

    bench.breakBlock(wall.get(4));

    assertThat(wall).allMatch(BlockRef::isAir);
    assertThat(bench.count(STONE)).isEqualTo(9);
    assertThat(beyond.isAir()).isFalse();
  }

  @Test
  void eachErasedBlockCostsTheToolOneDurability() {
    learn(3);
    FakeItem pick = silkPick("iron_pickaxe");
    List<BlockRef> wall = wall();

    bench.breakBlock(wall.get(4));

    assertThat(pick.damage()).isEqualTo(9);
  }

  @Test
  void aToolOneHitFromBreakingIsNotUsed() {
    learn(1);
    FakeItem pick = silkPick("iron_pickaxe");
    pick.setDamage(pick.maxDamage() - 1);
    BlockRef stone = terrain(5, Y, 5, "stone");

    BlockBreakEvent event = bench.breakBlock(stone);

    assertThat(event.isCancelled()).isFalse();
    assertThat(stone.isAir()).isFalse();
  }

  @Test
  void withoutASilkTouchToolOrTheWandNothingChanges() {
    learn(1);
    bench.player.inventory().setItem(2, FakeItem.tool("iron_pickaxe", 250));
    BlockRef stone = terrain(5, Y, 5, "stone");
    assertThat(bench.breakBlock(stone).isCancelled()).isFalse();

    silkPick("iron_pickaxe");
    bench.player.holding(FakeItem.of("stick"));
    assertThat(bench.breakBlock(stone).isCancelled()).isFalse();
    assertThat(stone.isAir()).isFalse();
  }

  @Test
  void withoutWreckingHandNothingIsErased() {
    bench.ability("enchanting", "architect", AbilitySlot.THIRD, 1);
    bench.player.holding(ChalkWandItem.create(ChalkWandItem.Mode.LINE));
    silkTool("iron_pickaxe");
    bench.player.inventory().setItem(2, silkTool("iron_pickaxe"));
    BlockRef stone = terrain(5, Y, 5, "stone");

    assertThat(bench.breakBlock(stone).isCancelled()).isFalse();
    assertThat(stone.isAir()).isFalse();
  }

  @Test
  void undoPutsTheTerrainBackFromTheInventory() {
    learn(3);
    silkPick("iron_pickaxe");
    List<BlockRef> wall = wall();
    bench.breakBlock(wall.get(4));

    boolean undone = WreckingHand.find().undo(bench.player, Set.of(ArchitectChalkLine.ID));
    bench.advance(40);

    assertThat(undone).isTrue();
    assertThat(wall).noneMatch(BlockRef::isAir);
    assertThat(bench.count(STONE)).isZero();
  }

  @Test
  void anUndoWithMissingItemsLeavesTheSpotEmpty() {
    learn(3);
    silkPick("iron_pickaxe");
    List<BlockRef> wall = wall();
    bench.breakBlock(wall.get(4));
    bench.player.inventory().removeItem(STONE, 4);

    WreckingHand.find().undo(bench.player, Set.of(ArchitectChalkLine.ID));
    bench.advance(40);

    assertThat(wall.stream().filter(BlockRef::isAir).count()).isEqualTo(4L);
    assertThat(bench.count(STONE)).isZero();
  }

  @Test
  void aProtectedBlockIsSkipped() {
    learn(3);
    silkPick("iron_pickaxe");
    List<BlockRef> wall = wall();
    BlockRef claimed = wall.get(0);
    Protector claim = new Claim(claimed.location());
    AdaptApi.protection().register(claim);
    try {
      bench.breakBlock(wall.get(4));
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(claimed.isAir()).isFalse();
    assertThat(wall.stream().filter(BlockRef::isAir).count()).isEqualTo(8L);
  }

  private PlayerInteractEvent leftClick(BlockRef block) {
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), block, BlockFace.UP, null, UseResult.ALLOW, UseResult.DEFAULT));
  }

  private BlockRef mockUnbreakable() {
    BlockRef bedrock = mock(BlockRef.class);
    when(bedrock.isAir()).thenReturn(false);
    when(bedrock.isLiquid()).thenReturn(false);
    when(bedrock.hardness()).thenReturn(-1F);
    return bedrock;
  }

  /** A stone wall three by three in the z=5 plane, middle block last aimed at from the south. */
  private List<BlockRef> wall() {
    List<BlockRef> wall = new java.util.ArrayList<>();
    for (int dy = 1; dy >= -1; dy--) {
      for (int dx = -1; dx <= 1; dx++) {
        wall.add(terrain(5 + dx, Y + dy, 5, "stone"));
      }
    }
    BlockRef target = wall.get(4);
    BlockRef before = bench.world.blockAt(5, Y, 4);
    bench.player.setLastTwoTargetBlocks(List.of(before, target));
    return wall;
  }

  private SilkenErasure learn(int level) {
    bench.ability("enchanting", "architect", AbilitySlot.THIRD, level);
    bench.upgrade("architect", WreckingHand.class, 1);
    bench.player.holding(ChalkWandItem.create(ChalkWandItem.Mode.LINE));
    return bench.handler("enchanting", "architect", AbilitySlot.THIRD, SilkenErasure.class);
  }

  private FakeItem silkPick(String type) {
    FakeItem pick = silkTool(type);
    bench.player.inventory().setItem(2, pick);
    return pick;
  }

  private static FakeItem silkTool(String type) {
    return FakeItem.tool(type, 250).enchant("silk_touch", 1);
  }

  private BlockRef terrain(int x, int y, int z, String type) {
    bench.world.set(x, y, z, type);
    return bench.world.blockAt(x, y, z);
  }

  private record Claim(Loc spot) implements Protector {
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
      return check != ProtectionCheck.BLOCK_BREAK || location.blockX() != spot.blockX() || location.blockY() != spot.blockY()
          || location.blockZ() != spot.blockZ();
    }
  }
}
