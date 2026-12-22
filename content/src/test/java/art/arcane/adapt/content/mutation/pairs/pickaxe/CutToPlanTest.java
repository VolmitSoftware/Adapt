package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.ReachMining;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Pickaxes leading Architect, second ability: sneak-mining inside a chalk rectangle digs out that layer of the plan. */
class CutToPlanTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id IRON_ORE = Id.minecraft("iron_ore");
  private static final int Y = 60;

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem pickaxe;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillArchitect.class));
    pickaxe = PickaxeKit.pickaxe(bench);
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private CutToPlan learn(int level) {
    bench.ability("pickaxe", "architect", AbilitySlot.SECOND, level);
    PickaxeKit.learn(bench, "architect", MasterBuilder.class, 1);
    bench.upgrade("pickaxe", Earthshaker.class, 1);
    return bench.handler("pickaxe", "architect", AbilitySlot.SECOND, CutToPlan.class);
  }

  /** A solid slab from x and z 0 to {@code size} minus one, three layers either side of the layer at {@code Y}. */
  private void slab(int size) {
    for (int x = 0; x < size; x++) {
      for (int z = 0; z < size; z++) {
        for (int y = Y - 2; y <= Y + 2; y++) {
          bench.world.set(x, y, z, "stone");
        }
      }
    }
  }

  private void chalk(int minX, int minZ, int maxX, int maxZ) {
    ItemRef wand = ChalkWandItem.create(ChalkWandItem.Mode.CUBE);
    ChalkWandItem.writePlan(wand, new ChalkWandItem.Plan(bench.world.uid(),
        List.of(new ChalkWandItem.Point(minX, Y, minZ), new ChalkWandItem.Point(maxX, Y, maxZ)), ChalkWandItem.Plane.XZ));
    bench.player.inventory().setOffHand(wand);
  }

  private BlockBreakEvent swing(int x, int z) {
    return bench.breakBlock(bench.world.blockAt(x, Y, z));
  }

  private int airInLayer(int size, int y) {
    int air = 0;
    for (int x = 0; x < size; x++) {
      for (int z = 0; z < size; z++) {
        if (bench.world.blockAt(x, y, z).isAir()) {
          air++;
        }
      }
    }
    return air;
  }

  @Test
  void carvesTheRectangleLayerAtTheSwungHeight() {
    learn(3);
    slab(11);
    chalk(0, 0, 10, 10);

    BlockBreakEvent event = swing(5, 5);
    bench.advance(300);

    assertThat(event.isCancelled()).isTrue();
    assertThat(airInLayer(11, Y)).isEqualTo(121);
    assertThat(airInLayer(11, Y - 1)).isZero();
    assertThat(airInLayer(11, Y + 1)).isZero();
  }

  @Test
  void aLowerLayerOfAFlatPlanIsCutToo() {
    learn(3);
    slab(11);
    chalk(0, 0, 10, 10);

    bench.breakBlock(bench.world.blockAt(5, Y - 2, 5));
    bench.advance(300);

    assertThat(airInLayer(11, Y - 2)).isEqualTo(121);
    assertThat(airInLayer(11, Y)).isZero();
  }

  @Test
  void theLayerWindowIsSevenAtLevelOneAndNineAtLevelTwo() {
    learn(1);
    slab(12);
    chalk(0, 0, 11, 11);

    swing(5, 5);
    bench.advance(400);

    assertThat(airInLayer(12, Y)).isEqualTo(49);
  }

  @Test
  void levelTwoCutsNineByNine() {
    learn(2);
    slab(12);
    chalk(0, 0, 11, 11);

    swing(5, 5);
    bench.advance(400);

    assertThat(airInLayer(12, Y)).isEqualTo(81);
  }

  @Test
  void eachBlockTakesAThirdOfThePickaxesBreakTime() {
    learn(3);
    slab(11);
    chalk(0, 0, 10, 10);
    double handTicks = 1D / ReachMining.breakDelta(bench.player, pickaxe, bench.world.blockAt(5, Y, 5));

    swing(5, 5);
    bench.advance(30);

    int expected = (int) Math.floor(30D / (handTicks / 3D));
    assertThat(airInLayer(11, Y)).isBetween(expected - 1, expected);
    assertThat(handTicks / 3D).isLessThan(handTicks);
  }

  @Test
  void earthshakerDoesNotBoreInsideTheRectangle() {
    learn(3);
    slab(11);
    chalk(0, 0, 10, 10);

    swing(5, 5);
    bench.advance(300);

    assertThat(bench.world.blockAt(5, Y + 1, 5).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(4, Y - 1, 6).type()).isEqualTo(STONE);
  }

  @Test
  void earthshakerStillBoresOutsideIt() {
    learn(3);
    for (int x = -3; x <= 3; x++) {
      for (int y = Y - 3; y <= Y + 3; y++) {
        bench.world.set(x, y, 2, "stone");
      }
    }
    chalk(20, 20, 30, 30);
    BlockRef origin = bench.world.blockAt(0, Y, 2);

    BlockBreakEvent event = bench.breakBlock(origin);
    origin.setType(Id.minecraft("air"), false);
    bench.advance(14);

    assertThat(event.isCancelled()).isFalse();
    assertThat(bench.world.blockAt(1, Y + 1, 2).isAir()).isTrue();
    assertThat(bench.world.blockAt(-1, Y - 1, 2).isAir()).isTrue();
  }

  @Test
  void nothingOutsideTheRectangleBreaks() {
    learn(3);
    slab(13);
    chalk(1, 1, 9, 9);

    swing(5, 5);
    bench.advance(300);

    assertThat(bench.world.blockAt(0, Y, 5).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(10, Y, 5).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(5, Y, 10).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(1, Y, 1).isAir()).isTrue();
  }

  @Test
  void discardKeepsOresButThrowsStoneAway() {
    CutToPlan plan = learn(3);
    slab(7);
    bench.world.set(2, Y, 2, "iron_ore");
    bench.world.set(3, Y, 4, "iron_ore");
    chalk(0, 0, 6, 6);
    bench.profile.getData().getPreferences().set(plan.getId().toString(), CutToPlan.DISCARD.id(),
        CommonPreferences.Toggle.ON.name());

    swing(3, 3);
    bench.advance(200);

    assertThat(bench.count(IRON_ORE)).isEqualTo(2);
    assertThat(bench.count(STONE)).isZero();
    assertThat(airInLayer(7, Y)).isEqualTo(49);
  }

  @Test
  void withoutDiscardTheStoneDrops() {
    learn(3);
    slab(7);
    chalk(0, 0, 6, 6);

    swing(3, 3);
    bench.advance(200);

    assertThat(bench.count(STONE)).isGreaterThan(40);
  }

  @Test
  void placedBlocksChestsAndSpawnersAreSkipped() {
    learn(3);
    slab(7);
    BlockRef placed = bench.world.blockAt(1, Y, 1);
    bench.world.set(2, Y, 2, "chest");
    bench.world.set(4, Y, 4, "spawner");
    chalk(0, 0, 6, 6);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class)))
          .thenAnswer((org.mockito.invocation.InvocationOnMock call) -> placed.equals(call.getArgument(0)));
      swing(3, 3);
      bench.advance(200);
    }

    assertThat(placed.type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(2, Y, 2).type()).isEqualTo(Id.minecraft("chest"));
    assertThat(bench.world.blockAt(4, Y, 4).type()).isEqualTo(Id.minecraft("spawner"));
    assertThat(airInLayer(7, Y)).isEqualTo(46);
  }

  @Test
  void theJobStopsBeforeThePickaxeDropsBelowTwo() {
    learn(3);
    slab(7);
    chalk(0, 0, 6, 6);
    pickaxe.setDamage(pickaxe.maxDamage() - 4);

    swing(3, 3);
    bench.advance(200);

    assertThat(pickaxe.maxDamage() - pickaxe.damage()).isEqualTo(2);
    assertThat(airInLayer(7, Y)).isEqualTo(2);
  }

  @Test
  void aSecondSwingDuringAJobStartsNoSecondJob() {
    learn(3);
    slab(11);
    chalk(0, 0, 10, 10);
    List<AdaptEffectEvent> cues = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_CUT_TO_PLAN);

    swing(5, 5);
    bench.advance(4);
    BlockBreakEvent second = swing(8, 8);

    assertThat(second.isCancelled()).isFalse();
    assertThat(cues).hasSize(1);
  }

  @Test
  void aClaimRefusesEveryBlock() {
    learn(3);
    slab(7);
    chalk(0, 0, 6, 6);
    Protector deny = new DenyBreaking();
    AdaptApi.protection().register(deny);
    try {
      swing(3, 3);
      bench.advance(200);
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(airInLayer(7, Y)).isZero();
  }

  @Test
  void withoutTheAbilityTheSwingIsAnOrdinaryBreak() {
    bench.kit.mutate("pickaxe", "architect");
    bench.upgrade("pickaxe", Earthshaker.class, 1);
    slab(7);
    chalk(0, 0, 6, 6);

    BlockBreakEvent event = swing(3, 3);
    bench.advance(200);

    assertThat(event.isCancelled()).isFalse();
    assertThat(airInLayer(7, Y)).isZero();
  }

  @Test
  void aSwingWithoutSneakingOrWithoutARectangleLeavesTheBlock() {
    learn(3);
    slab(7);
    chalk(0, 0, 6, 6);
    bench.player.setSneaking(false);

    BlockBreakEvent standing = swing(3, 3);
    bench.player.setSneaking(true);
    bench.player.inventory().setOffHand(FakeItem.empty());
    BlockBreakEvent unplanned = swing(3, 3);
    bench.advance(100);

    assertThat(standing.isCancelled()).isFalse();
    assertThat(unplanned.isCancelled()).isFalse();
    assertThat(airInLayer(7, Y)).isZero();
  }

  @Test
  void theCueCarriesTheLayerCorners() {
    learn(1);
    slab(11);
    chalk(0, 0, 10, 10);
    List<AdaptEffectEvent> cues = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_CUT_TO_PLAN);

    swing(5, 5);
    bench.advance(2);

    assertThat(cues).hasSize(1);
  }

  /** Refuses block breaking everywhere. */
  private static final class DenyBreaking implements Protector {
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
      return check != ProtectionCheck.BLOCK_BREAK;
    }
  }
}
