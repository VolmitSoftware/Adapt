package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Blocking, first ability: planting Living Wall grows a hedge out of the shield. */
class HedgerowTest {
  private static final int Y = SignatureBench.Y;
  /** The glass wall and the hedge stand in this row: the player faces +z and Living Wall rises 1.5 blocks ahead. */
  private static final int ROW = 2;
  private static final Id LEAVES = Id.minecraft("oak_leaves");
  private static final Id VINE = Id.minecraft("vine");
  private static final Id SAPLING = Id.minecraft("oak_sapling");
  private static final Id SEEDS = Id.minecraft("wheat_seeds");
  private static final Id GROUNDED = Id.adapt("herbalism/hedgerow");
  private static final int GROWN = 45;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Hedgerow hedgerow;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillBlocking.class));
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("herbalism", "blocking", AbilitySlot.FIRST, level);
    hedgerow = bench.handler("herbalism", "blocking", AbilitySlot.FIRST, Hedgerow.class);
    bench.upgrade("blocking", LivingWall.class, 1);
  }

  private void plant() {
    FakePlayer player = bench.player;
    player.setBlocking(true);
    player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(player, true));
    bench.advance(25);
    player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(player, false));
    player.setBlocking(false);
  }

  private int count(Id type) {
    int found = 0;
    for (int x = -6; x <= 6; x++) {
      for (int y = Y - 1; y <= Y + 5; y++) {
        for (int z = -2; z <= 5; z++) {
          found += bench.world.blockAt(x, y, z).type().equals(type) ? 1 : 0;
        }
      }
    }
    return found;
  }

  private BlockRef cell(int x, int up) {
    return bench.world.blockAt(x, Y + up, ROW);
  }

  @Test
  void aPlantedWallGrowsAFiveWideHedgeAroundTheGlassAndSpendsFourSaplings() {
    learn(1);
    bench.player.inventory().addItem(new FakeItem(SAPLING, 6));

    plant();
    bench.advance(GROWN);

    assertThat(count(LEAVES)).isEqualTo(5 * 3 - 3 * 2);
    assertThat(cell(-2, 0).type()).isEqualTo(LEAVES);
    assertThat(cell(2, 2).type()).isEqualTo(LEAVES);
    assertThat(cell(0, 2).type()).isEqualTo(LEAVES);
    assertThat(bench.world.blockAt(1, Y + 2, ROW + 1).type()).isEqualTo(VINE);
    assertThat(bench.count(SAPLING)).isEqualTo(2);
  }

  @Test
  void theHedgeGrowsOutFromTheShieldOverTwoSeconds() {
    learn(1);
    bench.player.inventory().addItem(new FakeItem(SAPLING, 4));

    plant();
    bench.advance(1);
    assertThat(cell(0, 2).type()).isNotEqualTo(LEAVES);
    assertThat(cell(-2, 2).type()).isNotEqualTo(LEAVES);

    bench.advance(GROWN);
    assertThat(cell(-2, 2).type()).isEqualTo(LEAVES);
  }

  @Test
  void theTopLevelHedgeIsNineWideAndFourHigh() {
    learn(3);
    bench.player.inventory().addItem(new FakeItem(SAPLING, 4));

    plant();
    bench.advance(GROWN);

    assertThat(count(LEAVES)).isEqualTo(9 * 4 - 3 * 2);
    assertThat(cell(-4, 3).type()).isEqualTo(LEAVES);
  }

  @Test
  void seedsPayWhenSaplingsAreShortAndTooFewGrowNothing() {
    learn(1);
    bench.player.inventory().addItem(new FakeItem(SAPLING, 3));
    bench.player.inventory().addItem(new FakeItem(SEEDS, 7));

    plant();
    bench.advance(GROWN);

    assertThat(count(LEAVES)).isZero();
    assertThat(bench.count(SAPLING)).isEqualTo(3);
    assertThat(bench.count(SEEDS)).isEqualTo(7);
  }

  @Test
  void eightSeedsPayForAHedge() {
    learn(1);
    bench.player.inventory().addItem(new FakeItem(SEEDS, 10));

    plant();
    bench.advance(GROWN);

    assertThat(count(LEAVES)).isEqualTo(9);
    assertThat(bench.count(SEEDS)).isEqualTo(2);
  }

  @Test
  void itGrowsOnlyIntoAirPlantsAndSnowAndPutsThePlantsBack() {
    learn(1);
    bench.player.inventory().addItem(new FakeItem(SAPLING, 4));
    bench.world.set(cell(-2, 0).pos(), FakeBlockState.of("stone"));
    bench.world.set(cell(2, 0).pos(), FakeBlockState.of("water"));
    bench.world.set(cell(-2, 1).pos(), FakeBlockState.of("poppy"));
    bench.world.set(cell(2, 1).pos(), FakeBlockState.of("snow"));

    plant();
    bench.advance(GROWN);

    assertThat(cell(-2, 0).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(cell(2, 0).type()).isEqualTo(Id.minecraft("water"));
    assertThat(cell(-2, 1).type()).isEqualTo(LEAVES);
    assertThat(cell(2, 1).type()).isEqualTo(LEAVES);

    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.advance(2);

    assertThat(cell(-2, 1).type()).isEqualTo(Id.minecraft("poppy"));
    assertThat(cell(2, 1).type()).isEqualTo(Id.minecraft("snow"));
  }

  @Test
  void aCellThePlayerMayNotBuildOnStaysOpen() {
    learn(1);
    bench.player.inventory().addItem(new FakeItem(SAPLING, 4));
    BlockRef claimed = cell(2, 2);
    Protector claim = refusing(claimed);
    AdaptApi.protection().register(claim);
    try {
      plant();
      bench.advance(GROWN);

      assertThat(claimed.isAir()).isTrue();
      assertThat(cell(-2, 2).type()).isEqualTo(LEAVES);
    } finally {
      AdaptApi.protection().unregister(claim);
    }
  }

  @Test
  void theHedgeWithersWithTheWallAndTheNextWaitsOutTheCooldown() throws ReflectiveOperationException {
    learn(1);
    LivingWall wall = bench.upgrade("blocking", LivingWall.class, 1);
    setField(wall.getConfig(), "cooldownMillisBase", 0L);
    setField(wall.getConfig(), "cooldownMillisPerLevel", 0L);
    bench.player.inventory().addItem(new FakeItem(SAPLING, 8));
    plant();
    bench.advance(GROWN);
    assertThat(count(LEAVES)).isEqualTo(9);

    bench.advance(400);
    assertThat(count(LEAVES)).isZero();
    assertThat(count(VINE)).isZero();

    // The bench's item codec drops durability, so the shield Living Wall hands back reads as worn out.
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    plant();
    bench.advance(GROWN);
    assertThat(wall.span(bench.player.uuid())).isNotNull();
    assertThat(count(LEAVES)).isZero();
    assertThat(bench.count(SAPLING)).isEqualTo(4);
  }

  @Test
  void theHedgeWithersAtTheEndOfItsOwnLife() {
    learn(1);
    hedgerow.getConfig().lifeMillisByLevel[0] = 3_000L;
    bench.player.inventory().addItem(new FakeItem(SAPLING, 4));
    plant();
    bench.advance(GROWN);
    assertThat(count(LEAVES)).isEqualTo(9);

    bench.advance(60 - GROWN + hedgerow.getConfig().shrinkTicks + 2);

    assertThat(count(LEAVES)).isZero();
  }

  @Test
  void aLogoutClearsTheHedgeAtOnce() {
    learn(1);
    bench.player.inventory().addItem(new FakeItem(SAPLING, 4));
    plant();
    bench.advance(GROWN);

    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.advance(1);

    assertThat(count(LEAVES)).isZero();
  }

  @Test
  void aBrokenHedgeBlockDropsNothingAndGivesNoXp() {
    learn(1);
    bench.player.inventory().addItem(new FakeItem(SAPLING, 4));
    plant();
    bench.advance(GROWN);

    BlockBreakEvent cut = bench.adapt.post(new BlockBreakEvent(bench.player, cell(-2, 0), true, 3));

    assertThat(cut.dropItems()).isFalse();
    assertThat(cut.experience()).isZero();
  }

  @Test
  void hostileMobsInFrontCannotJumpButOthersAndThoseBehindAreLeftAlone() {
    learn(1);
    bench.player.inventory().addItem(new FakeItem(SAPLING, 4));
    plant();
    bench.advance(GROWN);
    FakeLiving front = mob("zombie", 0.5D, ROW + 3.5D, EntityTrait.MONSTER, EntityTrait.ENEMY);
    FakeLiving far = mob("zombie", 0.5D, ROW + 7.5D, EntityTrait.MONSTER, EntityTrait.ENEMY);
    FakeLiving behind = mob("zombie", 3.5D, -1.5D, EntityTrait.MONSTER, EntityTrait.ENEMY);
    FakeLiving cow = mob("cow", -1.5D, ROW + 2.5D);

    bench.advance(hedgerow.getConfig().zoneIntervalTicks + 1);

    assertThat(front.modifier(Attributes.JUMP_STRENGTH, GROUNDED)).isNotNull();
    assertThat(front.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(1);
    assertThat(far.modifier(Attributes.JUMP_STRENGTH, GROUNDED)).isNull();
    assertThat(behind.modifier(Attributes.JUMP_STRENGTH, GROUNDED)).isNull();
    assertThat(cow.modifier(Attributes.JUMP_STRENGTH, GROUNDED)).isNull();
    assertThat(cow.hasEffect(Id.minecraft("slowness"))).isFalse();

    front.moveTo(new Loc(bench.world, 0.5D, Y, ROW + 9.5D));
    bench.advance(hedgerow.getConfig().zoneIntervalTicks + 1);
    assertThat(front.modifier(Attributes.JUMP_STRENGTH, GROUNDED)).isNull();
  }

  @Test
  void theZoneReachesFartherAtTheTopLevel() {
    learn(3);
    bench.player.inventory().addItem(new FakeItem(SAPLING, 4));
    plant();
    bench.advance(GROWN);
    FakeLiving zombie = mob("zombie", 0.5D, ROW + 6.2D, EntityTrait.MONSTER, EntityTrait.ENEMY);

    bench.advance(hedgerow.getConfig().zoneIntervalTicks + 1);

    assertThat(zombie.modifier(Attributes.JUMP_STRENGTH, GROUNDED)).isNotNull();
  }

  @Test
  void withoutJumpStrengthTheSlownessIsOneLevelHigher() {
    learn(1);
    bench.player.inventory().addItem(new FakeItem(SAPLING, 4));
    plant();
    bench.advance(GROWN);
    FakeLiving zombie = mob("zombie", 0.5D, ROW + 2.5D, EntityTrait.MONSTER, EntityTrait.ENEMY)
        .withoutAttributes(Attributes.JUMP_STRENGTH);

    bench.advance(hedgerow.getConfig().zoneIntervalTicks + 1);

    assertThat(zombie.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(2);
  }

  private FakeLiving mob(String type, double x, double z, EntityTrait... traits) {
    FakeLiving mob = bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, Y, z)));
    for (EntityTrait trait : traits) {
      mob.trait(trait);
    }
    bench.platform.host().track(mob);
    return mob;
  }

  private static void setField(Object target, String name, Object value) throws ReflectiveOperationException {
    Field field = target.getClass().getDeclaredField(name);
    field.setAccessible(true);
    field.set(target, value);
  }

  private static Protector refusing(BlockRef at) {
    return new Protector() {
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
        return check != ProtectionCheck.BLOCK_PLACE || location.blockX() != at.x() || location.blockY() != at.y()
            || location.blockZ() != at.z();
      }
    };
  }
}
