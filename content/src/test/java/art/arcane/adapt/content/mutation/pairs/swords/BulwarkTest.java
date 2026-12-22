package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Architect, third ability: Bulwark grows an off-hand placement into a wall mid-fight. */
class BulwarkTest {
  private static final Id COBBLE = Id.minecraft("cobblestone");
  private static final int Y = SignatureBench.Y;
  private static final int Z = 2;

  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillArchitect.class));
    swords.floor(4);
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, Y, 4.5D);
    zombie.setHealth(200D);
    swords.bench.player.inventory().setOffHand(new FakeItem(COBBLE, 16));
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void anOffHandPlacementInAFightGrowsAThreeByTwoWallAtTheFirstLevel() {
    learn(1);
    assertThat(swords.bench.handler("swords", "architect", AbilitySlot.THIRD, Bulwark.class)).isNotNull();
    fight();

    place(Hand.OFF_HAND);

    assertThat(wall(-1, 1, Y, Y + 1)).isEqualTo(6);
    assertThat(wall(-2, 2, Y, Y + 2)).isEqualTo(6);
    assertThat(swords.bench.player.inventory().offHand().amount()).isEqualTo(11);
  }

  @Test
  void theTopLevelGrowsAFiveByThreeWall() {
    learn(3);
    fight();

    place(Hand.OFF_HAND);

    assertThat(wall(-2, 2, Y, Y + 2)).isEqualTo(15);
  }

  @Test
  void outsideAFightThePlacementStaysOneBlock() {
    learn(3);

    place(Hand.OFF_HAND);

    assertThat(wall(-2, 2, Y, Y + 2)).isEqualTo(1);
  }

  @Test
  void aMainHandPlacementGrowsNothing() {
    learn(3);
    fight();

    place(Hand.MAIN_HAND);

    assertThat(wall(-2, 2, Y, Y + 2)).isEqualTo(1);
  }

  @Test
  void aClaimedCellIsRefusedAndNotSpent() {
    learn(1);
    fight();
    Protector claim = new ClaimedColumn(1);
    AdaptApi.protection().register(claim);
    try {
      place(Hand.OFF_HAND);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(wall(-1, 0, Y, Y + 1)).isEqualTo(4);
    assertThat(wall(1, 1, Y, Y + 1)).isZero();
    assertThat(swords.bench.player.inventory().offHand().amount()).isEqualTo(13);
  }

  @Test
  void theWallStopsWhenTheStackRunsOut() {
    learn(3);
    fight();
    swords.bench.player.inventory().setOffHand(new FakeItem(COBBLE, 3));

    place(Hand.OFF_HAND);

    assertThat(wall(-2, 2, Y, Y + 2)).isEqualTo(4);
    assertThat(swords.bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void theCooldownBlocksASecondWallAndShortensWithLevel() {
    learn(1);
    assertThat(bulwark().cooldownMillis(1)).isEqualTo(6_000L);
    assertThat(bulwark().cooldownMillis(3)).isEqualTo(4_000L);
    fight();
    place(Hand.OFF_HAND);

    swords.bench.world.set(0, Y, Z + 2, "cobblestone");
    swords.bench.adapt.post(placement(0, Z + 2, Hand.OFF_HAND));
    swords.bench.advance(1);

    assertThat(COBBLE.equals(swords.bench.world.blockAt(1, Y, Z + 2).type())).isFalse();
  }

  @Test
  void masonsEraserTakesAWallBlockBack() {
    learn(1);
    learnEraser();
    fight();
    place(Hand.OFF_HAND);
    int held = swords.bench.player.inventory().offHand().amount();
    swords.bench.player.setSneaking(true);

    swords.bench.adapt.post(new BlockDamageEvent(swords.bench.player, swords.bench.world.blockAt(1, Y, Z),
        FakeItem.tool("iron_sword", 250), false));

    assertThat(COBBLE.equals(swords.bench.world.blockAt(1, Y, Z).type())).isFalse();
    assertThat(swords.bench.count(COBBLE)).isEqualTo(held + 1);
  }

  @Test
  void cellsGrowFromTheCentreOutAndSkipThePlacedBlock() {
    List<int[]> cells = Bulwark.cells(5, 3, 14);

    assertThat(cells).hasSize(14);
    assertThat(cells.get(0)).containsExactly(-1, 0);
    assertThat(cells.stream().noneMatch((int[] cell) -> cell[0] == 0 && cell[1] == 0)).isTrue();
    assertThat(Bulwark.cells(3, 2, 14)).hasSize(5);
  }

  private void learn(int level) {
    swords.bench.ability("swords", "architect", AbilitySlot.THIRD, level);
  }

  /** Mason's Eraser comes through Wrecking Hand once Architect is mutated. */
  private void learnEraser() {
    swords.bench.upgrade("architect", WreckingHand.class, 1);
  }

  private Bulwark bulwark() {
    return swords.bench.handler("swords", "architect", AbilitySlot.THIRD, Bulwark.class);
  }

  private void fight() {
    swords.bench.kit.hit(swords.bench.player, zombie, 1D, false);
  }

  private void place(Hand hand) {
    swords.bench.world.set(0, Y, Z, "cobblestone");
    swords.bench.adapt.post(placement(0, Z, hand));
    swords.bench.advance(1);
  }

  private BlockPlaceEvent placement(int x, int z, Hand hand) {
    return new BlockPlaceEvent(swords.bench.player, swords.bench.world.blockAt(x, Y, z), FakeBlockState.of("air"), null,
        new FakeItem(COBBLE, 16), hand);
  }

  private int wall(int fromX, int toX, int fromY, int toY) {
    int count = 0;
    for (int x = fromX; x <= toX; x++) {
      for (int y = fromY; y <= toY; y++) {
        count += COBBLE.equals(swords.bench.world.blockAt(x, y, Z).type()) ? 1 : 0;
      }
    }
    return count;
  }

  private static final class ClaimedColumn implements Protector {
    private final int x;

    ClaimedColumn(int x) {
      this.x = x;
    }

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
      return check != ProtectionCheck.BLOCK_PLACE || location.blockX() != x;
    }
  }
}
