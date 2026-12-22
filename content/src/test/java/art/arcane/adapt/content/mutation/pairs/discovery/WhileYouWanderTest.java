package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.data.BlockStorePort;
import art.arcane.adapt.engine.data.OwnedPlacementsTest;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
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
import java.util.ArrayList;
import java.util.List;

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Herbalism, first ability: novelty XP far from a Harvest Moon field banks growth for it. */
class WhileYouWanderTest {
  private static final String[] BIOMES = {"jungle", "desert", "savanna", "badlands", "taiga", "swamp", "meadow"};

  @TempDir
  Path data;

  private SignatureBench bench;
  private WhileYouWander wander;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillHerbalism.class));
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void discoveryXpEarnedAwayBanksAStage() {
    learn(1);
    sweep(0);
    away();

    exploreSevenBiomes();

    assertThat(wander.read(bench.player)).singleElement().extracting(WhileYouWander.Field::stages).isEqualTo(1);
  }

  @Test
  void theTopLevelBanksFasterAndKeepsMoreFields() {
    learn(3);
    sweep(0);
    away();

    exploreSevenBiomes();

    assertThat(wander.read(bench.player).get(0).stages()).isEqualTo(2);
    assertThat(wander.fieldsKept(3)).isGreaterThan(wander.fieldsKept(1));
  }

  @Test
  void xpEarnedNearTheFieldBanksNothing() {
    learn(3);
    sweep(0);

    exploreSevenBiomes();

    assertThat(wander.read(bench.player).get(0).stages()).isZero();
  }

  @Test
  void orbExperienceBanksNothing() {
    learn(3);
    sweep(0);
    away();

    bench.adapt.post(new PlayerExpChangeEvent(bench.player, 500));

    assertThat(wander.read(bench.player).get(0).stages()).isZero();
  }

  @Test
  void theBankStopsAtSevenStages() {
    learn(3);
    sweep(0);
    away();

    wander.earned(bench.player, 100_000D);

    assertThat(wander.read(bench.player).get(0).stages()).isEqualTo(7);
  }

  @Test
  void comingBackGrowsTheFieldAndMarksItGrown() {
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    AdaptPorts.install(BlockStorePort.class, new OwnedPlacementsTest.MemoryBlockStore());
    learn(1);
    List<BlockRef> crops = sweep(0);
    away();
    wander.earned(bench.player, 300D);
    bench.player.moveTo(new Loc(bench.world, 2.5D, Y, 6.5D));

    wander.checkReturn(bench.player);
    bench.advance(80);

    for (BlockRef crop : crops) {
      assertThat(crop.state().age()).isEqualTo(3);
      assertThat(XpProvenance.isBonemealed(crop)).isTrue();
    }
    assertThat(wander.read(bench.player).get(0).stages()).isZero();
  }

  @Test
  void aNewFieldPastTheCapReplacesTheOldest() {
    learn(1);
    sweep(0);
    sweep(60);
    sweep(120);

    List<WhileYouWander.Field> fields = wander.read(bench.player);

    assertThat(fields).hasSize(2);
    assertThat(fields.get(0).x()).isGreaterThanOrEqualTo(60);
  }

  @Test
  void aProtectedFieldDoesNotGrow() {
    learn(1);
    List<BlockRef> crops = sweep(0);
    away();
    wander.earned(bench.player, 300D);
    bench.player.moveTo(new Loc(bench.world, 2.5D, Y, 6.5D));
    bench.platform.protection().deny(true);

    wander.checkReturn(bench.player);
    bench.advance(80);

    for (BlockRef crop : crops) {
      assertThat(crop.state().age()).isZero();
    }
  }

  private void learn(int level) {
    bench.ability("discovery", "herbalism", AbilitySlot.FIRST, level);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    wander = bench.handler("discovery", "herbalism", AbilitySlot.FIRST, WhileYouWander.class);
  }

  /** Ripe wheat in a row from {@code x}, swept with Harvest Moon and sown again; the seedlings. */
  private List<BlockRef> sweep(int x) {
    bench.player.moveTo(new Loc(bench.world, x + 0.5D, Y, 0.5D));
    BlockRef first = null;
    List<BlockRef> crops = new ArrayList<>();
    for (int dx = 0; dx < 5; dx++) {
      bench.world.set(new BlockPos(x + dx, Y - 1, 2), FakeBlockState.of("farmland"));
      bench.world.set(new BlockPos(x + dx, Y, 2), FakeBlockState.of("wheat").with("age", "7"));
      BlockRef crop = bench.world.blockAt(x + dx, Y, 2);
      crops.add(crop);
      first = first == null ? crop : first;
    }
    bench.player.setCooldown(Id.minecraft("iron_hoe"), 0);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), first, BlockFace.UP, first.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));
    for (int dx = 0; dx < 5; dx++) {
      bench.world.set(new BlockPos(x + dx, Y, 2), FakeBlockState.of("wheat").with("age", "0"));
    }
    return crops;
  }

  private void away() {
    bench.player.moveTo(new Loc(bench.world, 500.5D, Y, 0.5D));
  }

  /** Seven first biome finds at 15 novelty XP each: 105 XP. */
  private void exploreSevenBiomes() {
    SkillDiscovery discovery = (SkillDiscovery) bench.registry.getSkill("discovery");
    for (String biome : BIOMES) {
      assertThat(discovery.seeBiome(bench.player, Id.minecraft(biome))).isTrue();
    }
  }
}
