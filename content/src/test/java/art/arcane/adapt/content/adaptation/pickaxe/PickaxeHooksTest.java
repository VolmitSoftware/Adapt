package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.BlockScan;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The hooks pair abilities use to read and extend the base Pickaxes adaptations. */
class PickaxeHooksTest {
  private static final Id AIR = Id.minecraft("air");
  private static final Id STONE = Id.minecraft("stone");
  private static final Id RESISTANCE = Id.minecraft("resistance");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Miner", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_pickaxe", 250));
    adapt = TestAdapt.start(platform, List.of(SkillPickaxes.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    PickaxeRepair.pause(player, 0L);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void pauseHoldsBackRepairsUntilItEnds() {
    PickaxeRepairRhythm rhythm = learn(PickaxeRepairRhythm.class, 3);
    FakeItem pickaxe = FakeItem.tool("iron_pickaxe", 250).withDamage(100);
    player.holding(pickaxe);
    PickaxeRepair.pause(player, System.currentTimeMillis() + 60_000L);
    assertThat(PickaxeRepair.paused(player)).isTrue();

    for (int i = 0; i < 20; i++) {
      breakBlock(world.set(0, 60, 0, "stone").blockAt(0, 60, 0));
      platform.scheduler().advance(2);
    }
    assertThat(player.inventory().mainHand().damage()).isEqualTo(100);

    PickaxeRepair.pause(player, 0L);
    assertThat(PickaxeRepair.paused(player)).isFalse();
    assertThat(rhythm.getActiveLevel(player)).isPositive();
  }

  @Test
  void pauseStopsUnbreakablePactFromIgnoringWear() {
    learn(PickaxeUnbreakablePact.class, 5);
    ItemRef pickaxe = player.inventory().mainHand();
    PickaxeRepair.pause(player, System.currentTimeMillis() + 60_000L);
    for (int i = 0; i < 200; i++) {
      assertThat(adapt.post(new PlayerItemDamageEvent(player, pickaxe, 1, 1)).isCancelled()).isFalse();
    }

    PickaxeRepair.pause(player, 0L);
    boolean ignored = false;
    for (int i = 0; i < 200 && !ignored; i++) {
      ignored = adapt.post(new PlayerItemDamageEvent(player, pickaxe, 1, 1)).isCancelled();
    }
    assertThat(ignored).isTrue();
  }

  @Test
  void hardeningReportsStacksAndTierAndClears() {
    PickaxeStoneSkin skin = learn(PickaxeStoneSkin.class, 2);
    BlockRef stone = world.set(0, 60, 0, "stone").blockAt(0, 60, 0);
    for (int i = 0; i < 8; i++) {
      breakBlock(stone);
    }

    assertThat(PickaxeStoneSkin.stacks(player)).isEqualTo(8);
    assertThat(PickaxeStoneSkin.tier(player)).isEqualTo(2);

    PickaxeStoneSkin.spend(player);

    assertThat(PickaxeStoneSkin.stacks(player)).isZero();
    assertThat(PickaxeStoneSkin.tier(player)).isZero();
    assertThat(player.effect(RESISTANCE)).isNull();
    assertThat(skin.getActiveLevel(player)).isEqualTo(2);
  }

  @Test
  void addGivesATierFloorWithoutStoneSkinAndAddStacksNeedsItLearned() {
    PickaxeStoneSkin skin = learn(PickaxeStoneSkin.class, 1);
    profile.getData().getSkillLine("pickaxe").setAdaptation(skin, 0);
    assertThat(PickaxeStoneSkin.addStacks(player, 4)).isZero();

    skin.add(player, 8, 2, 5_000L);

    assertThat(PickaxeStoneSkin.tier(player)).isEqualTo(2);
    assertThat(player.effect(RESISTANCE).amplifier()).isEqualTo(1);

    PickaxeStoneSkin.spend(player);
    learn(PickaxeStoneSkin.class, 1);
    assertThat(PickaxeStoneSkin.addStacks(player, 9)).isEqualTo(4);
  }

  @Test
  void veinReadsVeinminersFloodAndOnVeinBrokenHearsTheBrokenSiblings() {
    learn(PickaxeVeinminer.class, 1);
    world.set(0, 60, 0, "iron_ore").set(1, 60, 0, "iron_ore").set(1, 61, 0, "iron_ore").set(0, 60, 2, "gold_ore");
    BlockRef origin = world.blockAt(0, 60, 0);

    assertThat(PickaxeVeinminer.vein(player, origin, 10)).hasSize(2);
    assertThat(PickaxeVeinminer.vein(player, origin, 1)).hasSize(1);
    assertThat(PickaxeVeinminer.vein(player, world.set(5, 60, 5, "stone").blockAt(5, 60, 5), 10)).isEmpty();

    List<Set<BlockRef>> heard = new ArrayList<>();
    subscriptions.add(PickaxeVeinminer.onVeinBroken((PlayerRef who, Id ore, BlockRef from, Set<BlockRef> broken) -> {
      assertThat(ore).isEqualTo(Id.minecraft("iron_ore"));
      heard.add(broken);
    }));
    player.setSneaking(true);
    breakBlock(origin);
    origin.setType(AIR, false);
    platform.scheduler().advance(1);

    assertThat(heard).singleElement().satisfies((Set<BlockRef> broken) -> assertThat(broken).hasSize(2));
  }

  @Test
  void onBoreHearsATunnelBorePlaneAndBatchesGetItsCells() {
    learn(PickaxeTunnelBore.class, 1);
    List<BlockFace> faces = new ArrayList<>();
    List<List<BlockRef>> batches = new ArrayList<>();
    subscriptions.add(PickaxeTunnelBore.onBore((PlayerRef who, BlockRef origin, BlockFace face, int width, int height) -> {
      assertThat(width).isEqualTo(1);
      assertThat(height).isEqualTo(2);
      faces.add(face);
    }));
    PickaxeBores.onBatch(Id.adapt("test/tunnel"), (PlayerRef who, List<BlockRef> cells) -> batches.add(cells));
    try {
      player.setSneaking(true);
      world.set(0, 60, 1, "stone").set(0, 61, 1, "stone");
      BlockRef origin = world.blockAt(0, 60, 1);
      breakBlock(origin);
      origin.setType(AIR, false);
      platform.scheduler().advance(1);
    } finally {
      PickaxeBores.remove(Id.adapt("test/tunnel"));
    }

    assertThat(faces).containsExactly(BlockFace.SOUTH);
    assertThat(batches).singleElement().satisfies((List<BlockRef> cells) -> assertThat(cells).hasSize(1));
  }

  @Test
  void travelFollowsPitchThenYaw() {
    assertThat(PickaxeBore.travel(new Loc(world, 0, 60, 0, 0F, 80F))).isEqualTo(BlockFace.DOWN);
    assertThat(PickaxeBore.travel(new Loc(world, 0, 60, 0, 0F, -80F))).isEqualTo(BlockFace.UP);
    assertThat(PickaxeBore.travel(new Loc(world, 0, 60, 0, 180F, 10F))).isEqualTo(BlockFace.NORTH);
  }

  @Test
  void fireSkipsAnEmptyBoreAndHandsCellsToEveryListener() {
    List<List<BlockRef>> heard = new ArrayList<>();
    PickaxeBores.onBatch(Id.adapt("test/fire"), (PlayerRef who, List<BlockRef> cells) -> heard.add(cells));
    try {
      PickaxeBores.fire(player, List.of());
      PickaxeBores.fire(player, List.of(world.blockAt(0, 60, 0)));
    } finally {
      PickaxeBores.remove(Id.adapt("test/fire"));
    }
    PickaxeBores.fire(player, List.of(world.blockAt(0, 60, 0)));

    assertThat(heard).hasSize(1);
  }

  @Test
  void onScanHearsTheScanAndExtendMatchesAddsAndRanksBlocks() {
    learn(PickaxeQuarrySense.class, 1);
    player.setSneaking(true);
    world.set(2, 60, 0, "iron_ore").set(3, 60, 0, "amethyst_block");
    List<PickaxeQuarrySense.Scan> scans = new ArrayList<>();
    subscriptions.add(PickaxeQuarrySense.onScan(scans::add));
    subscriptions.add(PickaxeQuarrySense.extendMatches(new PickaxeQuarrySense.MatchRule() {
      @Override
      public boolean matches(PlayerRef who, Id block) {
        return block.equals(Id.minecraft("amethyst_block"));
      }

      @Override
      public int priority(PlayerRef who, Id block) {
        return 5;
      }
    }));

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    adapt.awaitTicks(() -> !scans.isEmpty(), 5_000L);

    assertThat(scans).singleElement().satisfies((PickaxeQuarrySense.Scan scan) -> {
      assertThat(scan.player()).isSameAs(player);
      assertThat(scan.level()).isEqualTo(1);
      assertThat(scan.expiresAt()).isGreaterThan(System.currentTimeMillis());
      assertThat(scan.matches()).extracting(BlockScan.Match::block)
          .startsWith(Id.minecraft("amethyst_block")).contains(Id.minecraft("iron_ore"));
    });
  }

  @Test
  void boreCutsATunnelOneSectionATickAndEndsWhereStopSays() {
    PickaxeTunnelBore bore = learn(PickaxeTunnelBore.class, 1);
    ItemRef pick = FakeItem.tool("iron_pickaxe", 250);
    player.holding(FakeItem.empty());
    for (int z = 2; z <= 6; z++) {
      world.set(0, 60, z, "stone").set(0, 61, z, "stone");
    }
    world.set(0, 61, 3, "dirt");

    boolean started = bore.bore(player, pick, new Loc(world, 0.5D, 60D, 2.5D), new Vec3(0D, 0D, 1D), 1, 5,
        (BlockRef cell) -> cell.z() == 5);

    assertThat(started).isTrue();
    assertThat(world.blockAt(0, 60, 2).type()).isEqualTo(STONE);
    platform.scheduler().advance(1);
    assertThat(world.blockAt(0, 60, 2).isAir()).isTrue();
    assertThat(world.blockAt(0, 60, 3).type()).isEqualTo(STONE);
    platform.scheduler().advance(5);
    assertThat(world.blockAt(0, 60, 3).isAir()).isTrue();
    assertThat(world.blockAt(0, 61, 3).type()).isEqualTo(Id.minecraft("dirt"));
    assertThat(world.blockAt(0, 61, 4).isAir()).isTrue();
    assertThat(world.blockAt(0, 60, 5).type()).isEqualTo(STONE);
    assertThat(world.blockAt(0, 60, 6).type()).isEqualTo(STONE);
    assertThat(pick.damage()).isEqualTo(5);
  }

  @Test
  void boreRefusesANonPickaxeAndAnEmptyTunnel() {
    PickaxeTunnelBore bore = learn(PickaxeTunnelBore.class, 1);
    Loc start = new Loc(world, 0.5D, 60D, 2.5D);

    assertThat(bore.bore(player, FakeItem.of("stick"), start, new Vec3(0D, 0D, 1D), 1, 3, (BlockRef cell) -> false))
        .isFalse();
    assertThat(bore.bore(player, FakeItem.tool("iron_pickaxe", 250), start, new Vec3(0D, 0D, 1D), 1, 0,
        (BlockRef cell) -> false)).isFalse();
  }

  @Test
  void tunnelRisesWithTheSlopeAndAVerticalDirectionBoresAShaft() {
    Loc start = new Loc(world, 0.5D, 60D, 0.5D);

    List<List<BlockRef>> sloped = PickaxeTunnelBore.tunnel(start, new Vec3(1D, 0.5D, 0D), 3, 3);
    assertThat(sloped.get(2)).hasSize(9).contains(world.blockAt(2, 61, -1), world.blockAt(2, 63, 1));

    List<List<BlockRef>> shaft = PickaxeTunnelBore.tunnel(start, new Vec3(0D, -1D, 0D), 2, 2);
    assertThat(shaft.get(1)).containsExactlyInAnyOrder(world.blockAt(0, 59, 0), world.blockAt(1, 59, 0),
        world.blockAt(0, 59, 1), world.blockAt(1, 59, 1));
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("pickaxe");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("pickaxe").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  private BlockBreakEvent breakBlock(BlockRef block) {
    return adapt.post(new BlockBreakEvent(player, block, true, 0));
  }
}
