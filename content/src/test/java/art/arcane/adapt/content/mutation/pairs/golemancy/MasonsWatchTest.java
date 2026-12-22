package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.addon.GolemData;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** A golem given a Chalk Line box puts back the player-placed blocks that anything but a player takes out. */
class MasonsWatchTest extends GolemAbilityTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");
  private final Set<BlockPos> playerPlaced = ConcurrentHashMap.newKeySet();
  private MockedStatic<XpProvenance> provenance;

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillArchitect.class;
  }

  @Override
  String partner() {
    return "architect";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @BeforeEach
  void placements() {
    GolemData.declare();
    provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS);
    provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class)))
        .thenAnswer(invocation -> playerPlaced.contains(((BlockRef) invocation.getArgument(0)).pos()));
  }

  @AfterEach
  void closeProvenance() {
    provenance.close();
  }

  @Test
  void anExplosionIsPutBackFromTheHomeChestAtLevelOne() {
    learn(1);
    GolemRig.Golem mason = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 2.5D, 9.5D);
    FakeContainer chest = rig.homeChest(mason, 8, 12);
    chest.addItem(new FakeItem(STONE, 10));
    List<BlockRef> wall = wall("stone");
    mark(mason);

    explode(creeper(), wall.subList(0, 2));
    run(60);

    assertThat(bench.placed(STONE, wall)).isEqualTo(wall.size());
    assertThat(chest.containsAtLeast(new FakeItem(STONE, 1), 8)).isTrue();
    assertThat(chest.containsAtLeast(new FakeItem(STONE, 1), 9)).isFalse();
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("5 blocks"));
  }

  @Test
  void aHigherLevelPutsBlocksBackFaster() {
    int slow = rebuiltWithin(1, 12);
    closeProvenance();
    stop();
    start();
    placements();
    int fast = rebuiltWithin(3, 12);

    assertThat(slow).isLessThan(fast);
    assertThat(fast).isEqualTo(5);
  }

  @Test
  void blocksTheOwnerBreaksLeaveThePlan() {
    learn(1);
    GolemRig.Golem mason = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 2.5D, 9.5D);
    rig.homeChest(mason, 8, 12).addItem(new FakeItem(STONE, 10));
    List<BlockRef> wall = wall("stone");
    mark(mason);

    BlockRef broken = wall.getFirst();
    bench.adapt.post(new BlockBreakEvent(bench.player, broken, true, 0));
    broken.setType(Id.minecraft("air"), false);
    explode(creeper(), List.of(broken, wall.get(1)));
    run(60);

    assertThat(broken.isAir()).isTrue();
    assertThat(wall.get(1).type()).isEqualTo(STONE);
  }

  @Test
  void tntAPlayerLitCountsAsTheirOwnEdit() {
    learn(1);
    GolemRig.Golem mason = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 2.5D, 9.5D);
    rig.homeChest(mason, 8, 12).addItem(new FakeItem(STONE, 10));
    List<BlockRef> wall = wall("stone");
    mark(mason);
    FakeEntity tnt = bench.world.add(new FakeEntity(Id.minecraft("tnt"), new Loc(bench.world, 1.5D, Y, 3.5D)));
    tnt.setResponsibleEntity(bench.player);

    explode(tnt, wall.subList(0, 2));
    run(60);

    assertThat(bench.placed(STONE, wall.subList(0, 2))).isZero();
  }

  @Test
  void aBlockTheStorageLacksIsSkippedAndNamed() {
    learn(1);
    GolemRig.Golem mason = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 2.5D, 9.5D);
    rig.homeChest(mason, 8, 12).addItem(new FakeItem(STONE, 10));
    List<BlockRef> wall = wall("stone");
    BlockRef planks = place(2, Y + 1, 5, FakeBlockState.of("oak_planks"));
    mark(mason);

    explode(creeper(), List.of(wall.getFirst(), planks));
    run(60);

    assertThat(wall.getFirst().type()).isEqualTo(STONE);
    assertThat(planks.isAir()).isTrue();
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("The mason is out of: 1 oak planks"));
  }

  @Test
  void aCellInAClaimTheOwnerCannotBuildInIsSkipped() {
    learn(1);
    GolemRig.Golem mason = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 2.5D, 9.5D);
    rig.homeChest(mason, 8, 12).addItem(new FakeItem(STONE, 10));
    List<BlockRef> wall = wall("stone");
    mark(mason);
    Protector claim = Claims.refusing(ProtectionCheck.BLOCK_PLACE, wall.getFirst());
    AdaptApi.protection().register(claim);
    try {
      explode(creeper(), wall.subList(0, 2));
      run(60);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(wall.getFirst().isAir()).isTrue();
    assertThat(wall.get(1).type()).isEqualTo(STONE);
  }

  @Test
  void stairsAndDoorsComeBackFacingTheWayTheyWere() {
    learn(1);
    GolemRig.Golem mason = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 2.5D, 9.5D);
    FakeContainer chest = rig.homeChest(mason, 8, 12);
    chest.addItem(new FakeItem(Id.minecraft("oak_stairs"), 4));
    chest.addItem(new FakeItem(Id.minecraft("oak_door"), 4));
    BlockRef stairs = place(1, Y, 5, FakeBlockState.of("oak_stairs").with("facing", "east").with("half", "top"));
    BlockRef lower = place(3, Y, 5, FakeBlockState.of("oak_door").with("facing", "south").with("half", "lower")
        .with("hinge", "right"));
    BlockRef upper = place(3, Y + 1, 5, FakeBlockState.of("oak_door").with("facing", "south").with("half", "upper")
        .with("hinge", "right"));
    mark(mason);

    explode(creeper(), List.of(stairs, lower, upper));
    run(80);

    assertThat(stairs.type()).isEqualTo(Id.minecraft("oak_stairs"));
    assertThat(stairs.state().property("facing")).isEqualTo("east");
    assertThat(stairs.state().property("half")).isEqualTo("top");
    assertThat(lower.state().property("half")).isEqualTo("lower");
    assertThat(upper.type()).isEqualTo(Id.minecraft("oak_door"));
    assertThat(upper.state().property("half")).isEqualTo("upper");
    assertThat(upper.state().property("facing")).isEqualTo("south");
    assertThat(chest.containsAtLeast(new FakeItem(Id.minecraft("oak_door"), 1), 3)).isTrue();
    assertThat(chest.containsAtLeast(new FakeItem(Id.minecraft("oak_door"), 1), 4)).isFalse();
  }

  @Test
  void nothingIsPutBackWhileTheOwnerIsOffline() {
    learn(1);
    GolemRig.Golem mason = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 2.5D, 9.5D);
    rig.homeChest(mason, 8, 12).addItem(new FakeItem(STONE, 10));
    List<BlockRef> wall = wall("stone");
    mark(mason);
    bench.player.setOnline(false);

    explode(creeper(), wall.subList(0, 2));
    run(60);

    assertThat(bench.placed(STONE, wall.subList(0, 2))).isZero();
  }

  @Test
  void naturalBlocksAreNotRecorded() {
    learn(1);
    GolemRig.Golem mason = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 2.5D, 9.5D);
    rig.homeChest(mason, 8, 12).addItem(new FakeItem(STONE, 10));
    wall("stone");
    bench.world.set(2, Y + 2, 5, "stone");
    BlockRef natural = bench.world.blockAt(2, Y + 2, 5);
    mark(mason);

    explode(creeper(), List.of(natural));
    run(60);

    assertThat(natural.isAir()).isTrue();
  }

  @Test
  void withoutTheAbilityTheGolemRecordsNothing() {
    mutateOnly();
    GolemRig.Golem mason = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 2.5D, 9.5D);
    rig.homeChest(mason, 8, 12).addItem(new FakeItem(STONE, 10));
    List<BlockRef> wall = wall("stone");
    mark(mason);

    explode(creeper(), wall.subList(0, 2));
    run(60);

    assertThat(bench.placed(STONE, wall.subList(0, 2))).isZero();
  }

  private int rebuiltWithin(int level, int ticks) {
    learn(level);
    GolemRig.Golem mason = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 2.5D, 9.5D);
    rig.homeChest(mason, 8, 12).addItem(new FakeItem(STONE, 10));
    List<BlockRef> wall = wall("stone");
    mark(mason);
    explode(creeper(), wall);
    run(ticks);
    return bench.placed(STONE, wall);
  }

  /** Five player-placed blocks in a row inside the marked box. */
  private List<BlockRef> wall(String type) {
    List<BlockRef> wall = new ArrayList<>();
    for (int x = 0; x <= 4; x++) {
      wall.add(place(x, Y, 4, FakeBlockState.of(type)));
    }
    return wall;
  }

  private BlockRef place(int x, int y, int z, BlockStateRef state) {
    bench.world.set(new BlockPos(x, y, z), state);
    playerPlaced.add(new BlockPos(x, y, z));
    return bench.world.blockAt(x, y, z);
  }

  private void mark(GolemRig.Golem mason) {
    ItemRef wand = ChalkWandItem.create(ChalkWandItem.Mode.CUBE);
    ChalkWandItem.writePlan(wand, new ChalkWandItem.Plan(bench.world.uid(),
        List.of(new ChalkWandItem.Point(0, Y, 4), new ChalkWandItem.Point(4, Y + 2, 6)), ChalkWandItem.Plane.XZ));
    bench.player.holding(wand);
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, mason.mob(), Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));
    bench.advance(1);
  }

  /** Runs the ability's own tick beside the server ticks, as its interval timer does. */
  private void run(int ticks) {
    MasonsWatch watch = handler(MasonsWatch.class);
    for (int tick = 0; tick < ticks; tick++) {
      watch.onTick();
      bench.advance(1);
    }
  }

  private FakeEntity creeper() {
    return bench.world.add(new FakeEntity(Id.minecraft("creeper"), new Loc(bench.world, 1.5D, Y, 3.5D)));
  }

  /** Posts the explosion, then clears its blocks as the server does after the event. */
  private void explode(FakeEntity source, List<BlockRef> blocks) {
    bench.adapt.post(new EntityExplodeEvent(source, source.location(), List.copyOf(blocks), 1F));
    for (BlockRef block : blocks) {
      block.setType(Id.minecraft("air"), false);
    }
  }
}
