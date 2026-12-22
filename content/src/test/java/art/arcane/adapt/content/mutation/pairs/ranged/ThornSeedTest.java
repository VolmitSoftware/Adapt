package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Herbalism, third ability: Thorn Seed grows a thicket of bushes and vines where the armed arrow lands. */
class ThornSeedTest {
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final int Y = SignatureBench.Y;
  private static final int X = 8;
  private static final int Z = 12;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillHerbalism.class));
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    archery = new Archery(bench);
    for (int x = 0; x <= 20; x++) {
      for (int z = 0; z <= 20; z++) {
        bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of("stone"));
      }
    }
    bench.player.moveTo(new Loc(bench.world, 8.5D, Y, 4.5D, 0F, 0F));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("ranged", "herbalism", AbilitySlot.THIRD, level);
  }

  private PlayerSwapHandItemsEvent press() {
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().offHand(),
        bench.player.inventory().mainHand()));
  }

  /** Presses the key, looses an arrow and lands it on the stone floor at the test spot. */
  private PlayerSwapHandItemsEvent seed() {
    PlayerSwapHandItemsEvent press = press();
    land(archery.loose());
    return press;
  }

  private void land(FakeProjectile arrow) {
    archery.hitBlock(arrow, new BlockPos(X, Y - 1, Z), BlockFace.UP);
  }

  private int bushes(int half) {
    int count = 0;
    for (int dx = -half - 2; dx <= half + 2; dx++) {
      for (int dz = -half - 2; dz <= half + 2; dz++) {
        if (bench.world.blockAt(X + dx, Y, Z + dz).type().equals(BUSH)) {
          count++;
        }
      }
    }
    return count;
  }

  private boolean slowed(FakeLiving target) {
    ThornSeed seed = bench.handler("ranged", "herbalism", AbilitySlot.THIRD, ThornSeed.class);
    return target.modifier(Attributes.MOVEMENT_SPEED, AdaptAttributeService.get().modifierKey(seed.getId().toString(), "thorn")) != null;
  }

  @Test
  void anArmedArrowGrowsAFiveByFiveThicketAtLevelOne() {
    learn(1);

    PlayerSwapHandItemsEvent press = seed();
    bench.advance(12);

    assertThat(press.isCancelled()).isTrue();
    assertThat(bushes(2)).isEqualTo(25);
    assertThat(bench.world.blockAt(X + 3, Y, Z).isAir()).isTrue();
    assertThat(bench.world.blockAt(X, Y, Z).state().property("age")).isEqualTo("1");
  }

  @Test
  void theThicketGrowsOutwardInARipple() {
    learn(1);

    seed();
    assertThat(bench.world.blockAt(X, Y, Z).type()).isEqualTo(BUSH);
    assertThat(bench.world.blockAt(X + 2, Y, Z).isAir()).isTrue();
    bench.advance(12);

    assertThat(bench.world.blockAt(X + 2, Y, Z).type()).isEqualTo(BUSH);
  }

  @Test
  void theTopLevelGrowsANineByNineThicket() {
    learn(3);

    seed();
    bench.advance(14);

    assertThat(bushes(4)).isEqualTo(81);
  }

  @Test
  void aSneakingPressDoesNothing() {
    learn(1);
    bench.player.setSneaking(true);

    PlayerSwapHandItemsEvent press = seed();
    bench.advance(12);

    assertThat(press.isCancelled()).isFalse();
    assertThat(bushes(2)).isZero();
  }

  @Test
  void anArrowWithoutThePressGrowsNothing() {
    learn(1);

    land(archery.loose());
    bench.advance(12);

    assertThat(bushes(2)).isZero();
  }

  @Test
  void theArmingFadesAfterFiveSeconds() {
    learn(1);
    press();
    bench.advance(101);

    land(archery.loose());
    bench.advance(12);

    assertThat(bushes(2)).isZero();
  }

  @Test
  void onlyTheFirstArrowAfterThePressCarriesTheSeed() {
    learn(1);
    press();
    FakeProjectile first = archery.loose();
    FakeProjectile second = archery.loose();

    archery.hitBlock(second, new BlockPos(X, Y - 1, 2), BlockFace.UP);
    assertThat(bench.world.blockAt(X, Y, 2).isAir()).isTrue();
    land(first);
    bench.advance(12);

    assertThat(bushes(2)).isEqualTo(25);
  }

  @Test
  void creaturesInsideAreSlowedAndScratchedEverySecond() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, X + 0.5D, Y, Z + 0.5D);
    double health = zombie.health();

    seed();
    bench.advance(25);

    assertThat(slowed(zombie)).isTrue();
    assertThat(zombie.health()).isEqualTo(health - 1D);
    bench.advance(20);
    assertThat(zombie.health()).isEqualTo(health - 2D);
  }

  @Test
  void aMobInAnEmptyCellInsideTheRadiusTakesNoThornDamage() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, X + 0.5D, Y, Z + 0.5D);
    double health = zombie.health();
    seed();
    bench.advance(6);
    bench.world.set(new BlockPos(X, Y, Z), FakeBlockState.of("air"));
    bench.advance(40);

    assertThat(bushes(2)).isEqualTo(24);
    assertThat(zombie.health()).isEqualTo(health);
    assertThat(slowed(zombie)).isFalse();
  }

  @Test
  void thePulseStopsAndReleasesTheThicketWhenTheArcherDisconnects() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, X + 0.5D, Y, Z + 0.5D);
    double health = zombie.health();
    seed();
    bench.player.setOnline(false);
    bench.advance(45);

    assertThat(bushes(2)).isZero();
    assertThat(zombie.health()).isEqualTo(health);
    assertThat(slowed(zombie)).isFalse();
  }

  @Test
  void aCreatureOutsideTheThicketIsLeftAlone() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, X + 5.5D, Y, Z + 0.5D);
    double health = zombie.health();

    seed();
    bench.advance(45);

    assertThat(slowed(zombie)).isFalse();
    assertThat(zombie.health()).isEqualTo(health);
  }

  @Test
  void yourOwnWolfAndOtherPlayersAreNotHurt() {
    learn(1);
    RangedMob wolf = RangedMob.pet(bench.platform, bench.player, X + 0.5D, Z + 0.5D);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, X + 1.5D, Y, Z + 0.5D)));

    seed();
    bench.advance(45);

    assertThat(wolf.health()).isEqualTo(20D);
    assertThat(slowed(wolf)).isFalse();
    assertThat(rival.health()).isEqualTo(rival.maxHealth());
  }

  @Test
  void theThicketWithersAfterItsLifeAndLeavesNoBlocks() {
    learn(1);

    seed();
    bench.advance(12);
    assertThat(bushes(2)).isEqualTo(25);
    bench.advance(200);

    assertThat(bushes(2)).isZero();
    assertThat(bench.world.blockAt(X, Y - 1, Z).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void aTopLevelThicketStandsFifteenSeconds() {
    learn(3);

    seed();
    bench.advance(280);
    assertThat(bushes(4)).isPositive();
    bench.advance(40);

    assertThat(bushes(4)).isZero();
  }

  @Test
  void cropsInTheThicketGrowAStageOnceWithoutXp() {
    learn(1);
    BlockPos soil = new BlockPos(X + 1, Y - 1, Z);
    bench.world.set(soil, FakeBlockState.of("farmland"));
    bench.world.set(new BlockPos(X + 1, Y, Z), FakeBlockState.of("wheat").with("age", "2"));

    seed();
    bench.advance(60);

    BlockRef wheat = bench.world.blockAt(X + 1, Y, Z);
    assertThat(wheat.state().age()).isEqualTo(3);
    assertThat(XpProvenance.isBonemealed(wheat)).isTrue();
  }

  @Test
  void vinesClingToWallsBesideTheBushes() {
    learn(1);
    bench.world.set(new BlockPos(X - 3, Y, Z), FakeBlockState.of("stone"));
    bench.world.set(new BlockPos(X - 3, Y + 1, Z), FakeBlockState.of("stone"));

    seed();
    bench.advance(12);

    BlockRef vine = bench.world.blockAt(X - 2, Y + 1, Z);
    assertThat(vine.type()).isEqualTo(Id.minecraft("vine"));
    assertThat(vine.state().property("west")).isEqualTo("true");
  }

  @Test
  void theCooldownRunsThirtyToTwentySeconds() {
    learn(1);
    ThornSeed seed = bench.handler("ranged", "herbalism", AbilitySlot.THIRD, ThornSeed.class);

    assertThat(seed.cooldownMillis(1)).isEqualTo(30_000L);
    assertThat(seed.cooldownMillis(2)).isEqualTo(25_000L);
    assertThat(seed.cooldownMillis(3)).isEqualTo(20_000L);
  }

  @Test
  void aSecondPressDuringTheCooldownIsNotClaimed() {
    learn(1);
    seed();
    bench.advance(12);

    PlayerSwapHandItemsEvent again = press();

    assertThat(again.isCancelled()).isFalse();
  }

  private Protector denyFrom(int x) {
    return new Protector() {
      @Override
      public String name() {
        return "claim";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                            @Nullable Id adaptation) {
        return check != ProtectionCheck.BLOCK_PLACE || location.x() < x;
      }
    };
  }

  @Test
  void aThicketThatOverlapsAClaimCannotHurtMobsInTheProtectedCells() {
    learn(1);
    Protector claim = denyFrom(X + 1);
    FakeLiving safe = MutationKit.zombie(bench.world, X + 1.5D, Y, Z + 0.5D);
    FakeLiving exposed = MutationKit.zombie(bench.world, X + 0.5D, Y, Z + 0.5D);
    double health = safe.health();
    AdaptApi.protection().register(claim);
    try {
      seed();
      bench.advance(25);
      assertThat(bushes(2)).isEqualTo(15);
      assertThat(safe.health()).isEqualTo(health);
      assertThat(slowed(safe)).isFalse();
      assertThat(exposed.health()).isEqualTo(health - 1D);
    } finally {
      AdaptApi.protection().unregister(claim);
    }
  }

  @Test
  void aDeniedPlacementGrowsNothingAndKeepsTheCooldownFree() {
    learn(1);
    ThornSeed seed = bench.handler("ranged", "herbalism", AbilitySlot.THIRD, ThornSeed.class);
    Protector claim = denyFrom(0);
    AdaptApi.protection().register(claim);
    try {
      seed();
      bench.advance(12);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bushes(2)).isZero();
    assertThat(bench.ready(seed)).isTrue();
  }
}
