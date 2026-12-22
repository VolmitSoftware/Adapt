package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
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
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mockStatic;

/** Pickaxes leading Architect, third ability: a bore that breaks into open space lays its rock as a floor across it. */
class SpanworkTest {
  private static final Id COBBLE = Id.minecraft("cobblestone");
  private static final Id STONE = Id.minecraft("stone");
  private static final Id STAIRS = Id.minecraft("cobblestone_stairs");
  private static final Id LAVA = Id.minecraft("lava");
  private static final int FLOOR = 58;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillArchitect.class));
    bench.player.holding(FakeItem.tool("diamond_pickaxe", 1561));
    bench.player.setSneaking(true);
    bench.player.inventory().setItem(20, new FakeItem(COBBLE, 64));
    bench.world.drops(STONE, List.of(FakeItem.of("cobblestone")));
    rock(2);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private Spanwork learn(int level) {
    bench.ability("pickaxe", "architect", AbilitySlot.THIRD, level);
    PickaxeKit.learn(bench, "architect", MasterBuilder.class, 1);
    bench.upgrade("pickaxe", Earthshaker.class, 1);
    return bench.handler("pickaxe", "architect", AbilitySlot.THIRD, Spanwork.class);
  }

  @Test
  void aBoreBreakingIntoOpenSpaceLaysAThreeWideSpan() {
    learn(1);

    bore();

    for (int z = 3; z <= 10; z++) {
      for (int x = -1; x <= 1; x++) {
        assertThat(bench.world.blockAt(x, FLOOR, z).type()).isEqualTo(COBBLE);
      }
    }
    assertThat(bench.world.blockAt(0, FLOOR, 11).isAir()).isTrue();
    assertThat(bench.world.blockAt(2, FLOOR, 5).isAir()).isTrue();
  }

  @Test
  void theBoresRubbleIsLaidBeforeInventoryCobble() {
    learn(1);

    bore();

    assertThat(carried(COBBLE)).isEqualTo(64 - (24 - 8));
  }

  @Test
  void rubbleThatGoesIntoTheSpanIsNeverAlsoDropped() {
    learn(1);

    bore();

    assertThat(groundItems(COBBLE)).isZero();
    assertThat(bench.count(COBBLE)).isEqualTo(64 - (24 - 8));
  }

  @Test
  void theSpanStopsAtSolidGround() {
    learn(3);
    for (int x = -3; x <= 3; x++) {
      for (int y = 56; y <= 62; y++) {
        bench.world.set(x, y, 12, "stone");
      }
    }

    bore();

    assertThat(bench.world.blockAt(0, FLOOR, 11).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(0, FLOOR, 12).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(0, FLOOR + 1, 11).type()).isNotEqualTo(STONE);
  }

  @Test
  void levelOneRunsEightBlocks() {
    learn(1);
    bore();
    assertThat(bench.world.blockAt(0, FLOOR, 10).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(0, FLOOR, 11).isAir()).isTrue();
  }

  @Test
  void levelTwoRunsSixteenLong() {
    learn(2);
    bore();
    assertThat(bench.world.blockAt(0, FLOOR, 18).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(0, FLOOR, 19).isAir()).isTrue();
  }

  @Test
  void lavaAndWaterUnderTheSpanAreCapped() {
    learn(1);
    bench.world.set(0, FLOOR, 5, "lava");
    bench.world.set(1, FLOOR, 6, "water");

    bore();

    assertThat(bench.world.blockAt(0, FLOOR, 5).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(1, FLOOR, 6).type()).isEqualTo(COBBLE);
  }

  @Test
  void aLavaLakeBelowTheFaceTriggersTheSpanEvenWithGroundBeneath() {
    learn(1);
    for (int z = 3; z <= 12; z++) {
      for (int x = -1; x <= 1; x++) {
        bench.world.set(x, 57, z, "stone");
        bench.world.set(x, FLOOR, z, "lava");
      }
    }

    bore();

    assertThat(bench.world.blockAt(0, FLOOR, 6).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(1, FLOOR, 10).type()).isEqualTo(COBBLE);
  }

  @Test
  void theTopLevelAddsACurbOnBothEdges() {
    learn(3);

    bore();

    assertThat(bench.world.blockAt(-1, FLOOR + 1, 6).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(1, FLOOR + 1, 6).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(0, FLOOR + 1, 6).isAir()).isTrue();
  }

  @Test
  void lowerLevelsLayNoCurb() {
    learn(2);

    bore();

    assertThat(bench.world.blockAt(-1, FLOOR + 1, 6).isAir()).isTrue();
  }

  @Test
  void aSlopedBoreLaysTheSpanAsStairsAtTheSameSlope() {
    learn(1);
    look(-30F);

    bore();

    assertThat(bench.world.blockAt(0, FLOOR + 1, 3).type()).isEqualTo(STAIRS);
    assertThat(bench.world.blockAt(1, FLOOR + 3, 5).type()).isEqualTo(STAIRS);
  }

  @Test
  void aSpanNeverGoesIntoASpaceAnEntityOccupies() {
    learn(1);
    bench.world.add(new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 0.5D, FLOOR, 5.5D)));

    bore();

    assertThat(bench.world.blockAt(0, FLOOR, 5).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, FLOOR, 7).type()).isEqualTo(COBBLE);
  }

  @Test
  void claimedSpaceIsRefusedAndTheRubbleIsHandedBack() {
    learn(1);
    Protector deny = new DenyPlacing();
    AdaptApi.protection().register(deny);
    try {
      bore();
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(bench.world.blockAt(0, FLOOR, 4).isAir()).isTrue();
    assertThat(bench.count(COBBLE)).isEqualTo(64 + 8);
  }

  @Test
  void spanBlocksCarryThePlacedFlag() {
    learn(1);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      bore();
      provenance.verify(() -> XpProvenance.recordPlacement(any(BlockRef.class), any(PlayerRef.class)), atLeast(24));
    }
  }

  @Test
  void aBoreIntoSolidRockLaysNothing() {
    learn(1);
    rock(3);

    bore();

    assertThat(bench.world.blockAt(0, FLOOR, 4).isAir()).isTrue();
    assertThat(bench.count(COBBLE)).isEqualTo(64 + 8);
  }

  @Test
  void groundWithinThreeBlocksBelowTheFaceLaysNothing() {
    learn(1);
    bench.world.set(0, 57, 3, "stone");

    bore();

    assertThat(bench.world.blockAt(0, FLOOR, 4).isAir()).isTrue();
  }

  @Test
  void withoutTheLearnedAbilityNothingIsLaid() {
    bench.kit.mutate("pickaxe", "architect");
    bench.upgrade("pickaxe", Earthshaker.class, 1);

    bore();

    assertThat(bench.world.blockAt(0, FLOOR, 4).isAir()).isTrue();
  }

  @Test
  void theSpanSendsItsOwnCue() {
    learn(1);
    List<AdaptEffectEvent> cues = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_SPANWORK);

    bore();

    assertThat(cues).hasSize(1);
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

  private int groundItems(Id type) {
    return bench.count(type) - carried(type);
  }

  private void rock(int z) {
    for (int x = -3; x <= 3; x++) {
      for (int y = 57; y <= 63; y++) {
        bench.world.set(x, y, z, "stone");
      }
    }
  }

  private void bore() {
    BlockRef origin = bench.world.blockAt(0, 60, 2);
    bench.breakBlock(origin);
    origin.setType(Id.minecraft("air"), false);
    bench.advance(80);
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
