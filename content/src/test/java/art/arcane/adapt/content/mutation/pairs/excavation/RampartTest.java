package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

/** Excavation leading Blocking, second ability: Rampart raises Living Wall as a wall of the ground's own block. */
class RampartTest {
  private static final int Y = SignatureBench.Y;
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id GLASS = Id.minecraft("tinted_glass");

  @TempDir
  Path data;

  private SignatureBench bench;
  private LivingWall wall;
  private Landshaper landshaper;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillBlocking.class));
    bench.player.holding(FakeItem.of("stick"));
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.teleport(new Loc(bench.world, 0.5D, Y, 0.5D, 0F, 0F), TeleportCause.PLUGIN);
    for (int x = -6; x <= 6; x++) {
      for (int z = -3; z <= 8; z++) {
        bench.world.set(x, Y - 1, z, "dirt");
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "blocking", AbilitySlot.SECOND, level, Map.of());
    landshaper = Ground.landshaper(bench);
    wall = bench.upgrade("blocking", LivingWall.class, 1);
  }

  private void plant() {
    bench.player.setBlocking(true);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    bench.advance(25);
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
    bench.advance(2);
  }

  /** A creature whose teleport has not landed yet, as on Paper. */
  private static final class LateZombie extends FakeLiving {
    private CompletableFuture<Boolean> arrival;

    private LateZombie(Loc at) {
      super(Id.minecraft("zombie"), at);
    }

    @Override
    public CompletableFuture<Boolean> teleport(Loc destination, TeleportCause cause) {
      arrival = new CompletableFuture<>();
      return arrival;
    }
  }

  private BlockRef cell(int x, int y, int z) {
    return bench.world.blockAt(x, y, z);
  }

  /** Rampart blocks standing two ahead of the player. */
  private int standing(Id type) {
    int count = 0;
    for (int x = -6; x <= 6; x++) {
      for (int y = Y; y <= Y + 4; y++) {
        count += cell(x, y, 2).type().equals(type) ? 1 : 0;
      }
    }
    return count;
  }

  @Test
  void theFirstLevelRaisesFiveByTwoOfTheGroundsBlock() {
    learn(1);

    plant();

    assertThat(standing(DIRT)).isEqualTo(10);
    assertThat(cell(-2, Y + 1, 2).type()).isEqualTo(DIRT);
    assertThat(cell(3, Y, 2).isAir()).isTrue();
    assertThat(cell(0, Y + 2, 2).isAir()).isTrue();
    assertThat(wall.span(bench.player.uuid()).blocks()).hasSize(10);
  }

  @Test
  void theHeldKeyThatRaisedTheWallNeverTakesItDownButANewPressDoes() {
    learn(1);
    plant();
    for (int repeat = 0; repeat < 6; repeat++) {
      press();
      bench.advance(4);
    }
    assertThat(standing(DIRT)).as("held").isEqualTo(10);

    bench.advance(11);
    press();

    assertThat(standing(DIRT)).as("pressed again").isZero();
  }

  private void press() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, null,
        bench.player.inventory().mainHand(), cell(0, Y, 2), BlockFace.NORTH, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  @Test
  void theSecondLevelRaisesSevenByThree() {
    learn(2);

    plant();

    assertThat(standing(DIRT)).isEqualTo(21);
    assertThat(cell(3, Y + 2, 2).type()).isEqualTo(DIRT);
  }

  @Test
  void theTopLevelRaisesNineByThreeWithAFiringSlitAtEyeHeight() {
    learn(3);

    plant();

    assertThat(standing(DIRT)).isEqualTo(26);
    assertThat(cell(0, Y + 1, 2).isAir()).as("the slit").isTrue();
    assertThat(cell(0, Y, 2).type()).isEqualTo(DIRT);
    assertThat(cell(0, Y + 2, 2).type()).isEqualTo(DIRT);
    assertThat(cell(4, Y + 1, 2).type()).isEqualTo(DIRT);
  }

  @Test
  void stoneUnderfootRaisesStone() {
    learn(1);
    bench.world.set(0, Y - 1, 0, "stone");

    plant();

    assertThat(cell(0, Y, 2).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void sandUnderfootRaisesSandstoneThatCannotFall() {
    learn(1);
    bench.world.set(0, Y - 1, 0, "sand");

    plant();

    assertThat(cell(0, Y, 2).type()).isEqualTo(Id.minecraft("sandstone"));
  }

  @Test
  void placedGroundGetsTheGlassWall() {
    learn(1);
    PlacedBlocks store = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(bench.world.blockAt(0, Y - 1, 0), bench.player);

      plant();

      assertThat(standing(DIRT)).isZero();
      assertThat(standing(GLASS)).isGreaterThan(0);
    } finally {
      store.uninstall();
    }
  }

  @Test
  void creaturesInTheCellsAreHeavedToTheFarSideAndHurt() {
    learn(1);
    FakeLiving zombie = Ground.hostile(bench, landshaper, 0.5D, Y, 2.5D);

    plant();

    assertThat(zombie.location().z()).isGreaterThanOrEqualTo(3D);
    assertThat(zombie.damageTaken()).isEqualTo(landshaper.slamDamage(bench.player));
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
    assertThat(zombie.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(1);
    assertThat(cell(0, Y, 2).type()).as("the cell rises once it is clear").isEqualTo(DIRT);
  }

  @Test
  void theWallHasNoGapWhenTheTeleportLandsLater() {
    learn(1);
    LateZombie zombie = bench.world.add(new LateZombie(new Loc(bench.world, 0.5D, Y, 2.5D)));

    plant();

    assertThat(zombie.arrival).as("sent to the far side").isNotNull();
    assertThat(cell(0, Y, 2).type()).isEqualTo(DIRT);
    assertThat(cell(0, Y + 1, 2).type()).isEqualTo(DIRT);
  }

  @Test
  void aCellWhoseOccupantCannotLeaveStaysEmpty() {
    learn(1);
    bench.world.set(0, Y, 3, "stone");
    bench.world.set(0, Y + 1, 3, "stone");
    FakeLiving zombie = Ground.hostile(bench, landshaper, 0.5D, Y, 2.5D);

    plant();

    assertThat(zombie.isDead()).isFalse();
    assertThat(zombie.location().z()).isLessThan(3D);
    assertThat(cell(0, Y, 2).isAir()).isTrue();
    assertThat(cell(0, Y + 1, 2).isAir()).isTrue();
    assertThat(cell(1, Y, 2).type()).isEqualTo(DIRT);
  }

  @Test
  void plantsInTheCellsAreClearedForTheWall() {
    learn(1);
    bench.world.set(0, Y, 2, "short_grass");

    plant();

    assertThat(standing(DIRT)).isEqualTo(10);
  }

  @Test
  void halfTheCellsBrokenDropsTheRest() {
    learn(1);
    plant();
    assertThat(standing(DIRT)).isEqualTo(10);

    for (int x = -2; x <= 2; x++) {
      bench.breakBlock(cell(x, Y, 2));
    }

    assertThat(standing(DIRT)).isZero();
  }

  @Test
  void fewerThanHalfBrokenLeavesTheRest() {
    learn(1);
    plant();

    bench.breakBlock(cell(0, Y, 2));

    assertThat(cell(0, Y, 2).isAir()).isTrue();
    assertThat(standing(DIRT)).isEqualTo(9);
  }

  @Test
  void rampartBlocksDropNothing() {
    learn(1);
    plant();

    for (int x = -2; x <= 2; x++) {
      bench.breakBlock(cell(x, Y, 2));
    }

    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void theWallAndItsShieldGoAtExpiry() {
    learn(1);
    plant();
    assertThat(bench.player.inventory().offHand().isEmpty()).as("the shield stands in the wall").isTrue();

    bench.advance(700);

    assertThat(standing(DIRT)).isZero();
    assertThat(bench.count(Id.minecraft("shield"))).isEqualTo(1);
  }

  @Test
  void aHigherLevelStandsLonger() {
    learn(3);
    plant();

    bench.advance(700);
    assertThat(standing(DIRT)).isGreaterThan(0);

    bench.advance(700);
    assertThat(standing(DIRT)).isZero();
  }
}
