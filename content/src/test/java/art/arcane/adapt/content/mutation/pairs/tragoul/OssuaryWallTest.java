package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCurseOfFrailty;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Architect, first ability: Ossuary Wall raises a block's look where you aim, throws back what it rises under. */
class OssuaryWallTest {
  private static final int Y = SignatureBench.Y;
  private static final Id BRICKS = Id.minecraft("stone_bricks");
  private static final Id BONE = Id.minecraft("bone_block");

  @TempDir
  Path data;

  private SignatureBench bench;
  private CrimsonTide tide;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillArchitect.class));
    for (int x = -12; x <= 12; x++) {
      for (int z = -12; z <= 12; z++) {
        bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of("stone"));
      }
    }
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    bench.player.setHealth(20D);
    bench.player.teleport(new Loc(bench.world, 0.5D, Y, 0.5D, 0F, 45F), TeleportCause.PLUGIN);
    bench.player.holding(FakeItem.of("stone_bricks"));
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakSwapHoldingABlockRaisesAFiveWideThreeHighWallOfThatBlock() {
    learn(1, 1);

    PlayerSwapHandItemsEvent swap = swap();
    bench.advance(8);

    assertThat(swap.isCancelled()).isTrue();
    for (int x = -2; x <= 2; x++) {
      for (int up = 0; up < 3; up++) {
        assertThat(typeAt(x, Y + up, 2)).as("x %d row %d", x, up).isEqualTo(BRICKS);
      }
    }
    assertThat(typeAt(3, Y, 2)).isEqualTo(Id.minecraft("air"));
    assertThat(typeAt(0, Y + 3, 2)).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void theRowsRiseOneAfterAnother() {
    learn(1, 1);

    swap();
    bench.advance(2);
    assertThat(typeAt(0, Y, 2)).isEqualTo(BRICKS);
    assertThat(typeAt(0, Y + 2, 2)).isEqualTo(Id.minecraft("air"));
    bench.advance(8);

    assertThat(typeAt(0, Y + 2, 2)).isEqualTo(BRICKS);
  }

  @Test
  void theWallIsAsWideAsTheMasterBuilderFacePlusTwo() {
    learn(1, 3);

    swap();
    bench.advance(8);

    assertThat(typeAt(4, Y, 2)).isEqualTo(BRICKS);
    assertThat(typeAt(-4, Y, 2)).isEqualTo(BRICKS);
    assertThat(typeAt(5, Y, 2)).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void aBlockThatCannotStandAsALookShowsAsBone() {
    learn(1, 1);
    bench.player.holding(FakeItem.of("sand"));

    swap();
    bench.advance(8);

    assertThat(typeAt(0, Y, 2)).isEqualTo(BONE);
    assertThat(typeAt(2, Y + 2, 2)).isEqualTo(BONE);
  }

  @Test
  void noItemIsSpentAndTheHeldBlockStaysInTheHand() {
    learn(1, 1);
    FakeItem held = FakeItem.of("stone_bricks");
    held.setAmount(5);
    bench.player.holding(held);

    swap();
    bench.advance(8);

    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(5);
  }

  @Test
  void theGestureNeedsSneakingAndAPlaceableBlock() {
    learn(1, 1);
    bench.player.setSneaking(false);
    PlayerSwapHandItemsEvent standing = swap();
    bench.player.setSneaking(true);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    PlayerSwapHandItemsEvent sword = swap();
    bench.advance(8);

    assertThat(standing.isCancelled()).isFalse();
    assertThat(sword.isCancelled()).isFalse();
    assertThat(typeAt(0, Y, 2)).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void threeHeartsOfBloodComeFromHealthAtTheFirstLevel() {
    learn(1, 1);

    swap();

    assertThat(bench.player.health()).isCloseTo(14D, within(1.0E-9D));
  }

  @Test
  void bloodNeverTakesYouBelowTwoHeartsSoAPoorCasterRaisesNothing() {
    learn(1, 1);
    bench.player.setHealth(9D);

    PlayerSwapHandItemsEvent tooPoor = swap();
    bench.advance(8);

    assertThat(tooPoor.isCancelled()).isFalse();
    assertThat(bench.player.health()).isCloseTo(9D, within(1.0E-9D));
    assertThat(typeAt(0, Y, 2)).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void theTopLevelCostsTwoHearts() {
    learn(3, 1);

    swap();

    assertThat(bench.player.health()).isCloseTo(16D, within(1.0E-9D));
  }

  @Test
  void theReservoirPaysBeforeHealth() {
    learn(1, 1);
    tide.fillUndrained(bench.player, 6D);

    swap();

    assertThat(bench.player.health()).isCloseTo(20D, within(1.0E-9D));
    assertThat(tide.blood(bench.player)).isCloseTo(0D, within(1.0E-9D));
  }

  @Test
  void theWallDrawsOnlyOnSpotsThePlayerMayBuildOnAndAGapStopsAtTheClaimEdge() {
    learn(1, 1);
    Protector claim = new Claim(1D);
    AdaptApi.protection().register(claim);
    try {
      swap();
      bench.advance(8);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(typeAt(0, Y, 2)).isEqualTo(BRICKS);
    assertThat(typeAt(-2, Y, 2)).isEqualTo(BRICKS);
    assertThat(typeAt(1, Y, 2)).isEqualTo(Id.minecraft("air"));
    assertThat(typeAt(2, Y, 2)).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void aCreatureInTheCellsIsThrownBackHurtAndCursedAndItsCellStaysOpen() {
    learn(1, 1);
    OverflowHealMob zombie = OverflowHealBench.hunter(bench, 0.5D, 2.5D);
    double before = zombie.health();

    swap();
    bench.advance(8);

    assertThat(zombie.velocity().z()).isPositive();
    assertThat(before - zombie.health()).isCloseTo(4D, within(1.0E-9D));
    assertThat(typeAt(0, Y, 2)).isEqualTo(Id.minecraft("air"));
    assertThat(typeAt(1, Y, 2)).isEqualTo(BRICKS);
  }

  @Test
  void creatureOneBlockInFrontIsThrownToo() {
    learn(1, 1);
    OverflowHealMob zombie = OverflowHealBench.hunter(bench, 0.5D, 1.5D);

    swap();

    assertThat(zombie.velocity().z()).isNegative();
    assertThat(zombie.health()).isLessThan(20D);
  }

  @Test
  void theTopLevelHurtsEightAndLevelsScaleTheDamage() {
    learn(3, 1);
    OverflowHealMob zombie = OverflowHealBench.hunter(bench, 0.5D, 2.5D);
    double before = zombie.health();

    swap();

    assertThat(before - zombie.health()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void claimedCreaturesAreLeftAlone() {
    learn(1, 1);
    OverflowHealMob villager = OverflowHealBench.hunter(bench, 0.5D, 2.5D);
    villager.trait(EntityTrait.VILLAGER);

    swap();

    assertThat(villager.health()).isEqualTo(20D);
    assertThat(villager.velocity().lengthSquared()).isZero();
  }

  @Test
  void noBreakTakesACellAndNothingDropsFromIt() {
    learn(1, 1);
    swap();
    bench.advance(8);
    BlockRef cell = bench.world.blockAt(0, Y, 2);

    BlockBreakEvent broken = bench.breakBlock(cell);

    assertThat(broken.isCancelled()).isTrue();
    assertThat(cell.type()).isEqualTo(BRICKS);
    assertThat(TemporaryBlocks.isHeld(cell)).isTrue();
  }

  @Test
  void theWallStandsThenSinksTopRowFirstOneRowEveryTenTicks() {
    learn(1, 1);
    swap();
    bench.advance(300);
    assertThat(typeAt(0, Y + 2, 2)).isEqualTo(BRICKS);

    bench.advance(8);
    assertThat(typeAt(0, Y + 2, 2)).isEqualTo(Id.minecraft("air"));
    assertThat(typeAt(0, Y + 1, 2)).isEqualTo(BRICKS);
    bench.advance(10);
    assertThat(typeAt(0, Y + 1, 2)).isEqualTo(Id.minecraft("air"));
    assertThat(typeAt(0, Y, 2)).isEqualTo(BRICKS);
    bench.advance(10);

    assertThat(typeAt(0, Y, 2)).isEqualTo(Id.minecraft("air"));
    assertThat(TemporaryBlocks.isHeld(bench.world.blockAt(0, Y, 2))).isFalse();
  }

  @Test
  void aLongerLevelStandsLonger() {
    learn(3, 1);
    swap();

    bench.advance(300);

    assertThat(typeAt(0, Y + 2, 2)).isEqualTo(BRICKS);
    bench.advance(210);
    assertThat(typeAt(0, Y + 2, 2)).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void theCooldownCountsFromWhenTheWallHasFallen() {
    OssuaryWall wall = learn(1, 1);
    swap();

    assertThat(bench.ready(wall)).isFalse();
    assertThat(wall.cooldownMillis(1)).isEqualTo(30_000L + ((300L + 2L + 20L) * 50L));
    assertThat(wall.cooldownMillis(3)).isEqualTo(20_000L + ((500L + 2L + 20L) * 50L));
  }

  @Test
  void aRestartPutsTheGroundBack() {
    learn(1, 1);
    swap();
    bench.advance(8);

    bench.restart();
    bench.advance(2);

    assertThat(typeAt(0, Y, 2)).isEqualTo(Id.minecraft("air"));
    assertThat(TemporaryBlocks.isHeld(bench.world.blockAt(0, Y, 2))).isFalse();
  }

  @Test
  void aCellAPlayerStandsInIsNeverFilled() {
    learn(1, 1);
    EntityRef other = bench.platform.player("Rival", 1.5D, Y, 2.5D);

    swap();
    bench.advance(8);

    assertThat(other.isValid()).isTrue();
    assertThat(typeAt(1, Y, 2)).isEqualTo(Id.minecraft("air"));
    assertThat(typeAt(-1, Y, 2)).isEqualTo(BRICKS);
  }

  private OssuaryWall learn(int level, int builder) {
    bench.ability("tragoul", "architect", AbilitySlot.FIRST, level);
    bench.upgrade("architect", MasterBuilder.class, builder);
    tide = bench.upgrade("tragoul", CrimsonTide.class, 1);
    return handler();
  }

  private OssuaryWall handler() {
    return bench.handler("tragoul", "architect", AbilitySlot.FIRST, OssuaryWall.class);
  }

  private PlayerSwapHandItemsEvent swap() {
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        FakeItem.of("air")));
  }

  private Id typeAt(int x, int y, int z) {
    return bench.world.blockAt(x, y, z).type();
  }

  private record Claim(double edge) implements Protector {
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
      return check != ProtectionCheck.BLOCK_PLACE || location == null || location.x() < edge;
    }
  }
}
