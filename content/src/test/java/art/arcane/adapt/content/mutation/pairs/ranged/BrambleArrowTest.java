package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockFertilizeEvent;
import art.arcane.adapt.platform.event.block.BlockGrowEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Herbalism, first ability: Bramble Arrow binds the creature it hits in a short-lived berry bush. */
class BrambleArrowTest {
  private static final BlockPos FEET = new BlockPos(0, SignatureBench.Y, 8);
  private static final BlockPos SOIL = new BlockPos(0, SignatureBench.Y - 1, 8);
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillHerbalism.class));
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    archery = new Archery(bench);
    bench.world.set(SOIL, FakeBlockState.of("grass_block"));
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private BlockRef feet() {
    return bench.world.blockAt(FEET);
  }

  private boolean rooted(FakeLiving target) {
    BrambleArrow bramble = bench.handler("ranged", "herbalism", AbilitySlot.FIRST, BrambleArrow.class);
    return target.modifier(Attributes.MOVEMENT_SPEED,
        AdaptAttributeService.get().modifierKey(bramble.getId().toString(), "bramble")) != null;
  }

  @Test
  void anArrowHitOnAZombieOnGrassBindsItInABush() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 1);

    archery.hit(archery.loose(), zombie, 3D);

    assertThat(feet().type()).isEqualTo(BUSH);
    assertThat(feet().state().property("age")).isEqualTo("1");
    assertThat(rooted(zombie)).isTrue();
  }

  @Test
  void theBindLastsTwoToThreeSecondsByLevel() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 1);
    archery.hit(archery.loose(), zombie, 3D);
    bench.advance(35);
    assertThat(rooted(zombie)).isTrue();
    bench.advance(10);
    assertThat(rooted(zombie)).isFalse();
    assertThat(feet().isAir()).isTrue();
    bench.advance(200);

    bench.kit.learn("ranged", "herbalism", AbilitySlot.FIRST, 3);
    archery.hit(archery.loose(), zombie, 3D);
    bench.advance(55);
    assertThat(rooted(zombie)).isTrue();
    bench.advance(10);
    assertThat(rooted(zombie)).isFalse();
  }

  @Test
  void thornsScratchOnePointEveryHalfSecond() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 1);
    double health = zombie.health();

    archery.hit(archery.loose(), zombie, 3D);
    bench.advance(45);

    assertThat(zombie.health()).isEqualTo(health - 4D);
    assertThat(zombie.lastDamageType()).isEqualTo(BUSH);
  }

  @Test
  void theTopLevelScratchesSixTimes() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 3);
    double health = zombie.health();

    archery.hit(archery.loose(), zombie, 3D);
    bench.advance(65);

    assertThat(zombie.health()).isEqualTo(health - 6D);
  }

  @Test
  void theSameMobIsNotBoundAgainForEightSeconds() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 1);
    archery.hit(archery.loose(), zombie, 3D);
    bench.advance(45);
    assertThat(feet().isAir()).isTrue();

    archery.hit(archery.loose(), zombie, 3D);
    assertThat(feet().isAir()).isTrue();
    bench.advance(120);
    archery.hit(archery.loose(), zombie, 3D);

    assertThat(feet().type()).isEqualTo(BUSH);
  }

  @Test
  void thereIsNoAbilityCooldownSoAnotherMobIsBoundAtOnce() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 1);
    bench.world.set(new BlockPos(3, SignatureBench.Y - 1, 8), FakeBlockState.of("grass_block"));
    FakeLiving second = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 8.5D);
    BrambleArrow bramble = bench.handler("ranged", "herbalism", AbilitySlot.FIRST, BrambleArrow.class);

    archery.hit(archery.loose(), zombie, 3D);
    archery.hit(archery.loose(), second, 3D);

    assertThat(bramble.cooldownMillis(1)).isZero();
    assertThat(rooted(zombie)).isTrue();
    assertThat(rooted(second)).isTrue();
  }

  @Test
  void aZombieInShortGrassIsBoundAndTheGrassReturnsAfterwards() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 1);
    bench.world.set(FEET, FakeBlockState.of("short_grass"));

    archery.hit(archery.loose(), zombie, 3D);
    assertThat(feet().type()).isEqualTo(BUSH);
    bench.advance(45);

    assertThat(feet().type()).isEqualTo(Id.minecraft("short_grass"));
  }

  @Test
  void sandAndStoneCarryABushToo() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 1);
    bench.world.set(SOIL, FakeBlockState.of("sand"));
    archery.hit(archery.loose(), zombie, 3D);
    assertThat(feet().type()).isEqualTo(BUSH);
    bench.advance(200);

    bench.world.set(SOIL, FakeBlockState.of("stone"));
    archery.hit(archery.loose(), zombie, 3D);

    assertThat(feet().type()).isEqualTo(BUSH);
  }

  @Test
  void aSurfaceThatIsNotNaturalGroundGetsNoBush() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 3);
    bench.world.set(SOIL, FakeBlockState.of("oak_planks"));

    archery.hit(archery.loose(), zombie, 3D);

    assertThat(feet().isAir()).isTrue();
    assertThat(rooted(zombie)).isFalse();
  }

  @Test
  void groundAPlayerPlacedGetsNoBush() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 1);
    XpProvenance.recordPlacement(bench.world.blockAt(SOIL), bench.player);

    archery.hit(archery.loose(), zombie, 3D);

    assertThat(feet().isAir()).isTrue();
  }

  @Test
  void aCreatureInAFlowerOrWaterGetsNoBush() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 3);
    bench.world.set(FEET, FakeBlockState.of("poppy"));
    archery.hit(archery.loose(), zombie, 3D);
    assertThat(feet().type()).isEqualTo(Id.minecraft("poppy"));

    bench.world.set(FEET, FakeBlockState.of("water"));
    archery.hit(archery.loose(), zombie, 3D);

    assertThat(feet().type()).isEqualTo(Id.minecraft("water"));
    assertThat(rooted(zombie)).isFalse();
  }

  @Test
  void fireFreesTheCreatureAndTheBushWithers() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 3);
    archery.hit(archery.loose(), zombie, 3D);
    zombie.setFireTicks(40);

    bench.advance(12);

    assertThat(rooted(zombie)).isFalse();
    assertThat(feet().isAir()).isTrue();
  }

  @Test
  void yourOwnWolfGetsNoBush() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 3);
    RangedMob wolf = RangedMob.pet(bench.platform, bench.player, 0.5D, 8.5D);
    zombie.remove();

    archery.hit(archery.loose(), wolf, 3D);

    assertThat(feet().isAir()).isTrue();
  }

  @Test
  void anEnemyPlayerIsOnlySlowedForASecondAndNotBound() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 1);
    zombie.remove();
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 0.5D, SignatureBench.Y, 8.5D)));

    archery.hit(archery.loose(), rival, 3D);

    assertThat(feet().isAir()).isTrue();
    assertThat(rival.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(rival.effect(SLOWNESS).durationTicks()).isEqualTo(20);
  }

  @Test
  void aPlayerIsSlowedOnlyOnceEveryTenSeconds() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 1);
    zombie.remove();
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 0.5D, SignatureBench.Y, 8.5D)));
    archery.hit(archery.loose(), rival, 3D);
    rival.removeEffect(SLOWNESS);
    bench.advance(100);

    archery.hit(archery.loose(), rival, 3D);
    assertThat(rival.hasEffect(SLOWNESS)).isFalse();
    bench.advance(110);
    archery.hit(archery.loose(), rival, 3D);

    assertThat(rival.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aPlayerYouMayNotDamageIsNotSlowed() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 1);
    zombie.remove();
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 0.5D, SignatureBench.Y, 8.5D)));
    Protector noPvp = protector(ProtectionCheck.PVP);
    AdaptApi.protection().register(noPvp);
    try {
      archery.hit(archery.loose(), rival, 3D);
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }

    assertThat(rival.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theBushCannotBeGrownOrBoneMealed() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 1);
    archery.hit(archery.loose(), zombie, 3D);

    BlockGrowEvent grow = bench.adapt.post(new BlockGrowEvent(feet(), FakeBlockState.of("sweet_berry_bush")));
    BlockFertilizeEvent meal = bench.adapt.post(new BlockFertilizeEvent(bench.player, feet(), List.of()));

    assertThat(grow.isCancelled()).isTrue();
    assertThat(meal.isCancelled()).isTrue();
  }

  @Test
  void aProtectedSpotGetsNoBush() {
    bench.ability("ranged", "herbalism", AbilitySlot.FIRST, 1);
    bench.world.set(FEET, FakeBlockState.of("short_grass"));
    Protector claim = protector(ProtectionCheck.BLOCK_PLACE);
    AdaptApi.protection().register(claim);
    try {
      archery.hit(archery.loose(), zombie, 3D);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(feet().type()).isEqualTo(Id.minecraft("short_grass"));
    assertThat(rooted(zombie)).isFalse();
  }

  private static Protector protector(ProtectionCheck denied) {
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
        return check != denied;
      }
    };
  }
}
