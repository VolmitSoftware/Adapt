package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Excavation, second ability: Sleeper Shot buries missed arrows that erupt under the next hostile. */
class SleeperShotTest {
  private static final int GROUND = SignatureBench.Y - 1;
  private static final BlockPos SPOT = new BlockPos(0, GROUND, 10);

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private SleeperShot sleeper;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillExcavation.class));
    archery = new Archery(bench);
    for (int x = -3; x <= 6; x++) {
      for (int z = 5; z <= 14; z++) {
        bench.world.set(new BlockPos(x, GROUND, z), FakeBlockState.of("grass_block"));
      }
    }
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(WorldDataPort.class);
    bench.close();
  }

  private void arm(int level) {
    bench.ability("ranged", "excavation", AbilitySlot.SECOND, level);
    sleeper = bench.handler("ranged", "excavation", AbilitySlot.SECOND, SleeperShot.class);
  }

  private FakeProjectile shoot(BlockPos at) {
    FakeProjectile arrow = archery.loose();
    archery.hitBlock(arrow, at, BlockFace.UP);
    return arrow;
  }

  private FakeLiving zombieAt(double x, double z) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
  }

  private void scan() {
    sleeper.onTick();
    bench.advance(1);
  }

  private List<FakeProjectile> arrowsOnTheGround() {
    List<FakeProjectile> arrows = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof FakeProjectile arrow && arrow.isValid() && Id.minecraft("arrow").equals(arrow.type())) {
        arrows.add(arrow);
      }
    }
    return arrows;
  }

  @Test
  void anArrowIntoGrassWithNoCreatureHitArmsAndLeavesTheWorld() {
    arm(1);

    FakeProjectile arrow = shoot(SPOT);

    assertThat(arrow.isValid()).isFalse();
    assertThat(arrowsOnTheGround()).isEmpty();
    FakeLiving zombie = zombieAt(0.5D, 10.5D);
    scan();
    assertThat(zombie.damageTaken()).isPositive();
  }

  @Test
  void anArrowIntoStoneOrAPlacedBlockDoesNotArm() {
    arm(3);
    bench.world.set(new BlockPos(2, GROUND, 10), FakeBlockState.of("stone"));
    FakeProjectile inStone = shoot(new BlockPos(2, GROUND, 10));
    assertThat(inStone.isValid()).isTrue();

    FakePlacements placements = new FakePlacements();
    AdaptPorts.install(WorldDataPort.class, placements);
    placements.setPlacement(bench.world.blockAt(SPOT), new WorldDataPort.Placement((int) (System.currentTimeMillis() / 1000L), 0, 0));
    FakeProjectile inPlaced = shoot(SPOT);

    assertThat(inPlaced.isValid()).isTrue();
  }

  @Test
  void aHostileOnTheBlockOrAnyOfTheEightAroundItSetsItOffAndTheArrowSurfaces() {
    arm(1);
    shoot(SPOT);
    FakeLiving corner = zombieAt(1.5D, 11.5D);
    FakeLiving away = zombieAt(3.5D, 10.5D);

    scan();

    assertThat(corner.damageTaken()).isPositive();
    assertThat(away.damageTaken()).isZero();
    assertThat(arrowsOnTheGround()).hasSize(1);
  }

  @Test
  void theEruptionIsTheImpactDamageTimesTheLevelBonus() {
    arm(1);
    shoot(SPOT);
    FakeLiving zombie = zombieAt(0.5D, 10.5D);
    scan();
    assertThat(zombie.damageTaken()).isEqualTo(6D * 1.25D);
    zombie.remove();

    bench.kit.learn("ranged", "excavation", AbilitySlot.SECOND, 3);
    shoot(SPOT);
    FakeLiving second = zombieAt(0.5D, 10.5D);
    scan();
    assertThat(second.damageTaken()).isEqualTo(6D * 1.75D);
  }

  @Test
  void anArrowThatCarriesMoreThanAFullDrawIsCappedAtAFullDraw() {
    arm(1);
    FakeProjectile arrow = archery.loose();
    arrow.setDamage(20D);
    archery.hitBlock(arrow, SPOT, BlockFace.UP);
    FakeLiving zombie = zombieAt(0.5D, 10.5D);

    scan();

    assertThat(zombie.damageTaken()).isEqualTo(6D * 1.25D);
  }

  @Test
  void theHitMobIsPinnedForTheLevelsHoldTime() {
    arm(2);
    shoot(SPOT);
    FakeLiving zombie = zombieAt(0.5D, 10.5D);

    scan();

    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, AdaptAttributeService.get().modifierKey(sleeper.getId().toString(), "pin"))).isNotNull();
  }

  @Test
  void aRaisedShieldDoesNotStopTheEruption() {
    arm(1);
    shoot(SPOT);
    List<Boolean> shielded = new ArrayList<>();
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, 0.5D, SignatureBench.Y, 10.5D)) {
      @Override
      public void damage(double amount, EntityRef source) {
        EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(this, source, source, DamageCause.ENTITY_ATTACK,
            Id.minecraft("player_attack"), amount, false, FinalDamage.IDENTITY, (BlockedDamage) (double base) -> base));
        shielded.add(hit.ignoreReductions());
        super.damage(amount, source);
      }
    };
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    bench.world.add(zombie);

    scan();

    assertThat(shielded).containsExactly(true);
  }

  @Test
  void aPlayerSetsItOffOnlyOnTheExactBlockForHalfDamageAndNoPin() {
    arm(1);
    shoot(SPOT);
    FakePlayer beside = bench.platform.player("Beside", 1.5D, SignatureBench.Y, 10.5D);
    scan();
    assertThat(beside.damageTaken()).isZero();

    FakePlayer on = bench.platform.player("On", 0.5D, SignatureBench.Y, 10.5D);
    scan();

    assertThat(on.damageTaken()).isEqualTo(6D * 0.5D);
    assertThat(on.modifier(Attributes.MOVEMENT_SPEED, AdaptAttributeService.get().modifierKey(sleeper.getId().toString(), "pin"))).isNull();
  }

  @Test
  void theFourthArrowAtTheFirstLevelRetiresTheOldest() {
    arm(1);
    BlockPos first = new BlockPos(-2, GROUND, 8);
    shoot(first);
    shoot(new BlockPos(0, GROUND, 8));
    shoot(new BlockPos(2, GROUND, 8));
    assertThat(arrowsOnTheGround()).isEmpty();

    shoot(new BlockPos(4, GROUND, 8));

    assertThat(arrowsOnTheGround()).hasSize(1);
    FakeLiving onOldest = zombieAt(-1.5D, 8.5D);
    scan();
    assertThat(onOldest.damageTaken()).isZero();
    FakeLiving onNewest = zombieAt(4.5D, 8.5D);
    scan();
    assertThat(onNewest.damageTaken()).isPositive();
  }

  @Test
  void anExpiredRecordDropsOneArrowWithTheOriginalPickupStatus() {
    arm(1);
    FakeProjectile arrow = archery.loose();
    arrow.setPickupRule(ArrowPickup.CREATIVE_ONLY);
    archery.hitBlock(arrow, SPOT, BlockFace.UP);

    bench.advance(401);
    scan();

    List<FakeProjectile> surfaced = arrowsOnTheGround();
    assertThat(surfaced).hasSize(1);
    assertThat(surfaced.get(0).pickupRule()).isEqualTo(ArrowPickup.CREATIVE_ONLY);
    bench.advance(400);
    scan();
    assertThat(arrowsOnTheGround()).hasSize(1);
  }

  @Test
  void anInfinityArrowNeverComesBackAsAPickup() {
    arm(1);
    FakeProjectile arrow = archery.loose();
    arrow.setPickupRule(ArrowPickup.DISALLOWED);
    archery.hitBlock(arrow, SPOT, BlockFace.UP);
    FakeLiving zombie = zombieAt(0.5D, 10.5D);

    scan();

    assertThat(arrowsOnTheGround()).hasSize(1);
    assertThat(arrowsOnTheGround().get(0).canPickup()).isFalse();
    assertThat(bench.count(Id.minecraft("arrow"))).isZero();
    assertThat(zombie.damageTaken()).isPositive();
  }

  @Test
  void noArmingWhereTheShooterMayNotDig() {
    arm(1);
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claim";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim, @Nullable Id adaptation) {
        return check != ProtectionCheck.BLOCK_BREAK;
      }
    };
    AdaptApi.protection().register(claim);
    FakeProjectile arrow;
    try {
      arrow = shoot(SPOT);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(arrow.isValid()).isTrue();
  }

  @Test
  void aKillWithTheShooterBeyondThirtyTwoBlocksDropsNoExperience() {
    arm(1);
    shoot(SPOT);
    FakeLiving zombie = zombieAt(0.5D, 10.5D);
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 80.5D));

    scan();
    EntityDeathEvent far = bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), 20));

    assertThat(far.droppedExp()).isZero();
  }

  @Test
  void aKillWithTheShooterNearKeepsTheExperience() {
    arm(1);
    shoot(SPOT);
    FakeLiving zombie = zombieAt(0.5D, 10.5D);

    scan();
    EntityDeathEvent near = bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), 20));

    assertThat(near.droppedExp()).isEqualTo(20);
  }

  @Test
  void recordsDropBackOnLogoutAndOnChunkUnload() {
    arm(3);
    bench.world.set(new BlockPos(-30, GROUND, 10), FakeBlockState.of("grass_block"));
    shoot(SPOT);
    shoot(new BlockPos(-30, GROUND, 10));
    assertThat(arrowsOnTheGround()).isEmpty();

    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(SPOT.x() >> 4, SPOT.z() >> 4), ChunkEvent.Phase.UNLOAD, false));
    assertThat(arrowsOnTheGround()).hasSize(1);

    bench.adapt.post(new PlayerQuitEvent(bench.player));
    assertThat(arrowsOnTheGround()).hasSize(2);
    FakeLiving zombie = zombieAt(0.5D, 10.5D);
    scan();
    assertThat(zombie.damageTaken()).isZero();
  }
}
