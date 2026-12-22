package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Excavation leading Axes, first ability: Thrown Spade throws the shovel, digs where it lands and brings it back. */
class ThrownSpadeTest {
  private static final int Y = SignatureBench.Y;
  private static final int WALL = 8;
  private static final Id SHOVEL = Id.minecraft("iron_shovel");
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem shovel;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillAxes.class));
    shovel = Ground.shovel();
    bench.player.holding(shovel);
    for (int x = -3; x <= 3; x++) {
      for (int y = Y - 1; y <= Y + 3; y++) {
        for (int z = WALL; z <= WALL + 2; z++) {
          bench.world.set(x, y, z, "dirt");
        }
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private ThrownSpade learn(int level) {
    Ground.setUp(bench, "axes", AbilitySlot.FIRST, level, Map.of());
    return bench.handler("excavation", "axes", AbilitySlot.FIRST, ThrownSpade.class);
  }

  private boolean swap() {
    PlayerSwapHandItemsEvent event = bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player,
        bench.player.inventory().mainHand(), bench.player.inventory().offHand()));
    return event.isCancelled();
  }

  private BlockRef face() {
    return bench.world.blockAt(0, Y, WALL);
  }

  private void land(BlockRef block) {
    bench.adapt.post(new ProjectileHitEvent(Ground.onlyBall(bench), null, block, BlockFace.NORTH));
    bench.advance(30);
  }

  private int dug() {
    int air = 0;
    for (int x = -3; x <= 3; x++) {
      for (int y = Y - 1; y <= Y + 3; y++) {
        for (int z = WALL; z <= WALL + 2; z++) {
          air += bench.world.blockAt(x, y, z).isAir() ? 1 : 0;
        }
      }
    }
    return air;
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

  @Test
  void aThrowDigsATwoByTwoFaceAndComesBackWithTheDirt() {
    learn(1);

    assertThat(swap()).isTrue();
    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
    land(face());

    assertThat(dug()).isEqualTo(4);
    assertThat(face().isAir()).isTrue();
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(SHOVEL);
    assertThat(carried(DIRT)).isEqualTo(4);
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void levelThreeDigsAThreeByThreeFaceTwoDeep() {
    ThrownSpade spade = learn(3);

    swap();
    land(face());

    assertThat(dug()).isEqualTo(18);
    assertThat(bench.world.blockAt(0, Y, WALL + 1).isAir()).isTrue();
    assertThat(spade.reserve(1)).isEqualTo(1 + 4 + 2);
    assertThat(spade.reserve(3)).isEqualTo(1 + 18 + 2);
  }

  @Test
  void theRemoteDigSkipsPlacedBlocksInTheFace() {
    learn(1);
    BlockRef placed = bench.world.blockAt(1, Y, WALL);
    PlacedBlocks store = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(placed, bench.player);

      swap();
      land(face());

      assertThat(placed.type()).isEqualTo(DIRT);
      assertThat(dug()).isEqualTo(3);
    } finally {
      store.uninstall();
    }
  }

  @Test
  void aPlacedStruckBlockDigsNothing() {
    learn(1);
    PlacedBlocks store = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(face(), bench.player);

      swap();
      land(face());

      assertThat(dug()).isZero();
      assertThat(bench.player.inventory().mainHand().type()).isEqualTo(SHOVEL);
    } finally {
      store.uninstall();
    }
  }

  /**
   * The flight carries the exact stack, stamped before it leaves the hand. The test platform's item codec keeps only
   * type and amount, so the stamped copy is read off the flying shovel rather than after the codec round trip.
   */
  @Test
  void theThrownStackKeepsItsEnchantmentsAndDamage() {
    learn(1);
    shovel.enchant("efficiency", 3);
    shovel.withDamage(10);

    swap();
    ItemRef flying = Ground.onlyBall(bench).item();

    assertThat(flying.type()).isEqualTo(SHOVEL);
    assertThat(flying.enchantmentLevel(Id.minecraft("efficiency"))).isEqualTo(3);
    assertThat(flying.damage()).isEqualTo(10 + 1);
    land(face());
    assertThat(carried(SHOVEL)).isEqualTo(1);
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void quittingMidFlightReturnsTheShovelOnJoinOnce() {
    learn(1);

    swap();
    ProjectileRef ball = Ground.onlyBall(bench);
    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.adapt.post(new ProjectileHitEvent(ball, null, face(), BlockFace.NORTH));
    bench.advance(30);
    bench.adapt.post(new PlayerJoinEvent(bench.player));
    bench.advance(5);
    bench.adapt.post(new PlayerJoinEvent(bench.player));
    bench.advance(5);

    int dropped = 0;
    for (FakeItemEntity item : bench.world.items()) {
      dropped += item.isValid() && item.item().type().equals(SHOVEL) ? item.item().amount() : 0;
    }
    assertThat(carried(SHOVEL) + dropped).isEqualTo(1);
    assertThat(ball.isValid()).isFalse();
  }

  @Test
  void aShovelBelowTheReserveIsNotThrown() {
    learn(1);
    shovel.withDamage(250 - 7);

    swap();

    assertThat(Ground.balls(bench)).isEmpty();
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(SHOVEL);
  }

  @Test
  void aHitDealsTheHotbarAxesDamageAndASunderStack() {
    learn(1);
    bench.player.inventory().setItem(3, FakeItem.tool("iron_axe", 250));
    FakeLiving zombie = Ground.hostile(bench, bench.handler("excavation", "axes", AbilitySlot.FIRST,
        ThrownSpade.class), 0.5D, Y, 4.5D);

    swap();
    ProjectileRef ball = Ground.onlyBall(bench);
    ball.teleport(zombie.location(), TeleportCause.PLUGIN);
    bench.adapt.post(new ProjectileHitEvent(ball, zombie, null, null));
    bench.advance(30);

    assertThat(zombie.damageTaken()).isCloseTo(9D, within(1.0E-9D));
    SunderingCleave cleave = bench.registry.getSkill("axes").getUpgrades().stream()
        .filter(SunderingCleave.class::isInstance).map(SunderingCleave.class::cast).findFirst().orElseThrow();
    assertThat(cleave.stacks(bench.player, zombie)).isEqualTo(1);
    assertThat(dug()).isZero();
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(SHOVEL);
  }

  @Test
  void theCooldownHoldsTheNextThrow() {
    learn(1);

    swap();
    land(face());
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(SHOVEL);

    swap();
    assertThat(Ground.balls(bench)).isEmpty();
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(SHOVEL);
  }

  @Test
  void sneakingSwapsHandsAsVanilla() {
    learn(1);
    bench.player.setSneaking(true);

    assertThat(swap()).isFalse();
    assertThat(Ground.balls(bench)).isEmpty();
  }

  @Test
  void theFaceLiesAcrossTheStruckSide() {
    BlockRef origin = bench.world.blockAt(0, Y, WALL);

    List<BlockRef> wall = ThrownSpade.face(origin, BlockFace.NORTH, 3, 1);
    assertThat(wall).hasSize(9).first().isEqualTo(origin);
    assertThat(wall).allMatch((BlockRef cell) -> cell.z() == WALL);
    List<BlockRef> floor = ThrownSpade.face(origin, BlockFace.UP, 2, 2);
    assertThat(floor).hasSize(8);
    assertThat(floor).anyMatch((BlockRef cell) -> cell.y() == Y - 1);
    assertThat(ThrownSpade.facing(new art.arcane.adapt.platform.value.Vec3(0D, 0D, 1D))).isEqualTo(BlockFace.NORTH);
  }
}
