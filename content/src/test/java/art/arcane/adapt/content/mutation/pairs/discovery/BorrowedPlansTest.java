package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Architect, first ability: Borrowed Plans copies the structure piece you stand in. */
class BorrowedPlansTest {
  private static final int Y = SignatureBench.Y;
  private static final Id IGLOO = Id.minecraft("igloo");
  private static final Id STONE = Id.minecraft("stone");
  private static final Id DOOR = Id.minecraft("oak_door");
  private static final Box HOUSE = new Box(4D, Y, 4D, 9D, Y + 4D, 9D);

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillArchitect.class));
    house();
    bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(IGLOO, IGLOO, HOUSE)));
    bench.player.teleport(new Loc(bench.world, 6.5D, Y, 6.5D), TeleportCause.PLUGIN);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aClickInsideTheHouseCopiesItsWholeBoxIntoTheTemplate() {
    learn(1);
    List<AdaptEffectEvent> outline = DiscoveryBench.cues(bench, "borrowed_plans");

    capture(emptyTemplate());

    ArchitectPattern pattern = held().pattern;
    assertThat(pattern).isNotNull();
    assertThat(pattern.width()).isEqualTo(5);
    assertThat(pattern.height()).isEqualTo(4);
    assertThat(pattern.depth()).isEqualTo(5);
    assertThat(outline).hasSize(4);
  }

  @Test
  void onPaperAClickIntoTheAirCopiesTheHouse() {
    learn(1);

    paperClick(InteractAction.RIGHT_CLICK_AIR, null, UseResult.DEFAULT);

    assertThat(held().hasPattern()).isTrue();
  }

  @Test
  void onPaperAnAirClickPostedAsAFarBlockClickCopiesTheHouseInsteadOfSettingACorner() {
    learn(1);

    paperClick(InteractAction.RIGHT_CLICK_BLOCK, bench.world.blockAt(6, Y + 1, 8), UseResult.DEFAULT);

    assertThat(held().hasPattern()).isTrue();
    assertThat(held().corner).isNull();
  }

  @Test
  void aClickWhoseItemUseWasRefusedCopiesNothing() {
    learn(1);

    paperClick(InteractAction.RIGHT_CLICK_AIR, null, UseResult.DENY);

    assertThat(held().hasPattern()).isFalse();
  }

  @Test
  void theCopyKeepsTheDoorAsOneUnitAndLeavesOutTheChestAndSpawner() {
    learn(1);

    capture(emptyTemplate());

    List<Id> types = new ArrayList<>();
    for (ArchitectPattern.Placement placement : held().pattern.placements(bench.world.blockAt(40, Y, 40), 0, false)) {
      types.add(placement.state().type());
    }
    assertThat(types).filteredOn(DOOR::equals).hasSize(1);
    assertThat(types).doesNotContain(Id.minecraft("chest"), Id.minecraft("spawner"));
    assertThat(types).contains(STONE);
  }

  @Test
  void theStampLaysBothDoorHalvesForOneDoorItem() {
    learn(1);
    capture(emptyTemplate());
    bench.player.inventory().setItem(8, new FakeItem(STONE, 64));
    bench.player.inventory().setItem(7, new FakeItem(STONE, 64));
    bench.player.inventory().setItem(6, new FakeItem(DOOR, 3));
    bench.player.teleport(new Loc(bench.world, 40.5D, Y, 36.5D), TeleportCause.PLUGIN);
    BlockRef ground = bench.world.blockAt(40, Y - 1, 40);
    bench.world.set(ground.pos(), FakeBlockState.of("grass_block"));

    stampOn(ground);
    bench.advance(10);
    stampOn(ground);
    bench.advance(40);

    BlockRef lower = find(DOOR, 36, 44);
    assertThat(lower).isNotNull();
    assertThat(lower.state().property("half")).isEqualTo("lower");
    assertThat(lower.relative(BlockFace.UP).type()).isEqualTo(DOOR);
    assertThat(bench.count(DOOR)).isEqualTo(2);
  }

  @Test
  void aLargeStructureIsCutDownAroundYouToTheLevelSide() {
    learn(1);
    Box keep = new Box(-40D, Y - 20D, -40D, 40D, Y + 20D, 40D);
    bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(Id.minecraft("stronghold"), Id.minecraft("stronghold"), keep)));

    capture(emptyTemplate());

    ArchitectPattern pattern = held().pattern;
    assertThat(pattern.width()).isEqualTo(16);
    assertThat(pattern.height()).isEqualTo(16);
    assertThat(pattern.depth()).isEqualTo(16);
  }

  @Test
  void theTopLevelCopiesUpTo32ASideAndKeepsThePlan() {
    BorrowedPlans plans = learn(3);
    Box keep = new Box(-40D, Y - 20D, -40D, 40D, Y + 20D, 40D);
    bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(Id.minecraft("stronghold"), Id.minecraft("stronghold"), keep)));

    capture(emptyTemplate());

    assertThat(held().pattern.width()).isEqualTo(32);
    assertThat(plans.plans(bench.player)).hasSize(1);
    assertThat(plans.planSlots(3)).isEqualTo(8);
  }

  @Test
  void aLevelTwoPlanLoadsOntoAFreshTemplate() {
    BorrowedPlans plans = learn(2);
    capture(emptyTemplate());
    int copied = held().pattern.fingerprint();
    assertThat(plans.plans(bench.player)).hasSize(1);

    bench.player.holding(emptyTemplate());
    assertThat(plans.load(bench.player, 0)).isTrue();

    assertThat(held().pattern.fingerprint()).isEqualTo(copied);
  }

  @Test
  void levelOneKeepsNoPlans() {
    BorrowedPlans plans = learn(1);

    capture(emptyTemplate());

    assertThat(plans.plans(bench.player)).isEmpty();
  }

  @Test
  void aStoredPlanSurvivesEncodingAndStaysSmall() {
    learn(1);
    capture(emptyTemplate());
    ArchitectPattern pattern = held().pattern;

    String encoded = BorrowedPlans.encode(pattern);

    assertThat(BorrowedPlans.decode(encoded).fingerprint()).isEqualTo(pattern.fingerprint());
    assertThat(encoded.length()).isLessThan(2_000);
    assertThat(BorrowedPlans.decode("not a plan")).isNull();
  }

  @Test
  void outsideAnyStructureTheTemplateStaysEmptyAndNoCooldownStarts() {
    BorrowedPlans plans = learn(1);
    bench.player.teleport(new Loc(bench.world, 60.5D, Y, 60.5D), TeleportCause.PLUGIN);

    capture(emptyTemplate());

    assertThat(held().hasPattern()).isFalse();
    assertThat(bench.ready(plans)).isTrue();
  }

  @Test
  void theCaptureCooldownRefusesASecondCopy() {
    BorrowedPlans plans = learn(1);
    capture(emptyTemplate());
    bench.advance(10);

    capture(emptyTemplate());

    assertThat(held().hasPattern()).isFalse();
    assertThat(bench.ready(plans)).isFalse();
  }

  @Test
  void withoutSkyhookNothingIsCopied() {
    bench.ability("discovery", "architect", AbilitySlot.FIRST, 3);

    capture(emptyTemplate());

    assertThat(held().hasPattern()).isFalse();
  }

  private BorrowedPlans learn(int level) {
    bench.ability("discovery", "architect", AbilitySlot.FIRST, level);
    bench.upgrade("architect", Skyhook.class, 1);
    return bench.handler("discovery", "architect", AbilitySlot.FIRST, BorrowedPlans.class);
  }

  /** A stone hut five wide and four tall with a door, a chest and a spawner inside. */
  private void house() {
    for (int x = 4; x <= 8; x++) {
      for (int z = 4; z <= 8; z++) {
        for (int y = Y; y <= Y + 3; y++) {
          boolean wall = x == 4 || x == 8 || z == 4 || z == 8 || y == Y + 3;
          if (wall) {
            bench.world.set(x, y, z, "stone");
          }
        }
      }
    }
    bench.world.set(new BlockPos(6, Y, 4), new FakeBlockState(DOOR, Map.of("half", "lower", "facing", "north")));
    bench.world.set(new BlockPos(6, Y + 1, 4), new FakeBlockState(DOOR, Map.of("half", "upper", "facing", "north")));
    bench.world.set(5, Y, 7, "chest");
    bench.world.set(7, Y, 7, "spawner");
  }

  private ItemRef emptyTemplate() {
    return MasonsTemplate.find().create(new MasonsTemplate.Data());
  }

  private void capture(ItemRef template) {
    bench.player.holding(template);
    DiscoveryBench.use(bench);
    bench.advance(1);
  }

  /** A right click with an empty template as Paper posts it when the client aimed at nothing: the block use denied. */
  private void paperClick(InteractAction action, BlockRef block, UseResult useItem) {
    bench.player.holding(emptyTemplate());
    BridgedPost.post(bench.adapt.bus(), () -> new PlayerInteractEvent(bench.player, action, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), block, block == null ? null : BlockFace.NORTH, null, UseResult.DENY, useItem));
    bench.advance(1);
  }

  private void stampOn(BlockRef block) {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), block, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private MasonsTemplate.Data held() {
    return MasonsTemplate.find().read(bench.player.inventory().mainHand()).orElseThrow();
  }

  private BlockRef find(Id type, int from, int to) {
    for (int x = from; x <= to; x++) {
      for (int z = from; z <= to; z++) {
        for (int y = Y; y <= Y + 4; y++) {
          BlockRef block = bench.world.blockAt(x, y, z);
          if (block.type().equals(type) && "lower".equals(block.state().property("half"))) {
            return block;
          }
        }
      }
    }
    return null;
  }
}
