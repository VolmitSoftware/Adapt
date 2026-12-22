package art.arcane.adapt.testkit;

import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.api.world.EntitySnapshotPort;
import art.arcane.adapt.api.world.ItemComponentPort;
import art.arcane.adapt.api.world.UseTimePort;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The testkit doubles of the new ref methods, ports and animal operations record and answer as documented. */
class RefsAndPortsFakesTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Tester", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform);
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void playerAttackChargeReadsWritesAndRefusesLikeSpigot() {
    assertThat(player.attackStrength()).isEqualTo(1.0F);
    assertThat(player.setAttackStrength(0.25F)).isTrue();
    assertThat(player.attackStrength()).isEqualTo(0.25F);
    assertThat(player.setAttackStrength(4.0F)).isTrue();
    assertThat(player.attackStrength()).isEqualTo(1.0F);

    player.attackStrength(0.5F, false);
    assertThat(player.setAttackStrength(1.0F)).isFalse();
    assertThat(player.attackStrength()).isEqualTo(0.5F);
  }

  @Test
  void playerAttackHitsAndEmptiesTheCharge() {
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 1.5D, 61D, 0.5D)));
    player.setAttributeBase(Id.minecraft("attack_damage"), 4.0D);

    assertThat(player.attack(zombie)).isTrue();

    assertThat(player.attacked()).containsExactly(zombie);
    assertThat(zombie.health()).isEqualTo(16.0D);
    assertThat(player.attackStrength()).isZero();
    zombie.remove();
    assertThat(player.attack(zombie)).isFalse();
  }

  @Test
  void playerRiptidePingAndMinedCountAreRecorded() {
    ItemRef trident = FakeItem.of("trident");

    assertThat(player.startRiptide(20, 8.0F, trident)).isTrue();
    player.pingMillis(85).mined(Id.minecraft("stone"), 12);

    assertThat(player.riptides()).containsExactly(new FakePlayer.Riptide(20, 8.0F, trident));
    assertThat(player.pingMillis()).isEqualTo(85);
    assertThat(player.minedCount(Id.minecraft("stone"))).isEqualTo(12);
    assertThat(player.minedCount(Id.minecraft("dirt"))).isZero();
  }

  @Test
  void mobHoldsCommandedTargetAndDelaysAttacks() {
    FakeMob piglin = FakeMob.at(world, Id.minecraft("piglin"), 3D, 61D, 3D);

    assertThat(piglin.commandAttack(player, 60)).isTrue();
    assertThat(piglin.delayAttack(10)).isTrue();
    assertThat(piglin.delaySpecial(40)).isTrue();

    assertThat(piglin.target()).isSameAs(player);
    assertThat(piglin.commandTicks()).isEqualTo(60);
    assertThat(piglin.attackDelay()).isEqualTo(10);
    assertThat(piglin.specialDelay()).isEqualTo(40);
    assertThat(piglin.resetFuse()).isFalse();
    assertThat(piglin.setMaxFuse(10)).isFalse();
  }

  @Test
  void creeperFuseResetsDelaysAndResizes() {
    FakeMob creeper = FakeMob.at(world, Id.minecraft("creeper"), 3D, 61D, 3D).swell(25);

    assertThat(creeper.delayAttack(10)).isTrue();
    assertThat(creeper.swell()).isEqualTo(15);
    assertThat(creeper.resetFuse()).isTrue();
    assertThat(creeper.swell()).isZero();
    assertThat(creeper.setMaxFuse(0)).isTrue();
    assertThat(creeper.maxFuse()).isEqualTo(1);
  }

  @Test
  void livingCollisionAndEntityFireImmunity() {
    FakeLiving blaze = world.add(new FakeLiving(Id.minecraft("blaze"), new Loc(world, 2D, 61D, 2D)));

    assertThat(blaze.collidable()).isTrue();
    blaze.setCollidable(false);
    blaze.setFireImmune(true);

    assertThat(blaze.collidable()).isFalse();
    assertThat(blaze.fireImmune()).isTrue();
    assertThat(player.fireImmune()).isFalse();
  }

  @Test
  void teleportKeepingRotationKeepsTheEntityLook() {
    FakeEntity cow = world.add(new FakeEntity(Id.minecraft("cow"), new Loc(world, 0D, 61D, 0D, 90.0F, 10.0F)));

    assertThat(cow.teleportKeepingRotation(new Loc(world, 8D, 62D, 8D, -45.0F, -30.0F), TeleportCause.PLUGIN).join()).isTrue();

    assertThat(cow.location()).isEqualTo(new Loc(world, 8D, 62D, 8D, 90.0F, 10.0F));
    assertThat(cow.keptRotationTeleports()).isEqualTo(1);
  }

  @Test
  void projectileGravityAccelerationAndDeflection() {
    FakeProjectile fireball = world.add(new FakeProjectile(Id.minecraft("fireball"), new Loc(world, 0D, 64D, 0D)));
    fireball.setVelocity(new Vec3(1.0D, 0.0D, 0.0D));
    fireball.setAcceleration(new Vec3(0.1D, 0.0D, 0.0D));
    fireball.setGravityScale(0.5D);

    fireball.deflect(new Vec3(0.0D, 0.0D, -5.0D), player);

    assertThat(fireball.gravityScale()).isEqualTo(0.5D);
    assertThat(fireball.velocity().z()).isCloseTo(-1.0D, within(1.0E-9D));
    assertThat(fireball.acceleration().z()).isCloseTo(-0.1D, within(1.0E-9D));
    assertThat(fireball.shooter()).isSameAs(player);
    fireball.deflect(Vec3.ZERO, null);
    assertThat(fireball.velocity().z()).isCloseTo(1.0D, within(1.0E-9D));
    assertThat(fireball.shooter()).isSameAs(player);
    assertThat(fireball.deflections()).isEqualTo(2);
  }

  @Test
  void projectilePickupItemAndChargedOnlyApplyToTheirKinds() {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), new Loc(world, 0D, 64D, 0D));
    FakeProjectile skull = new FakeProjectile(Id.minecraft("wither_skull"), new Loc(world, 0D, 64D, 0D));
    ItemRef tipped = FakeItem.of("tipped_arrow");

    arrow.setPickupItem(tipped);
    skull.setPickupItem(tipped);
    skull.setCharged(true);
    arrow.setCharged(true);

    assertThat(arrow.pickupItem()).isSameAs(tipped);
    assertThat(skull.pickupItem()).isNull();
    assertThat(skull.charged()).isTrue();
    assertThat(arrow.charged()).isFalse();
  }

  @Test
  void useTimesRecordRemainingAndStamps() {
    try (FakeUseTimes useTimes = FakeUseTimes.install()) {
      ItemRef bread = FakeItem.of("bread");
      assertThat(UseTimePort.current().setUseRemaining(player, 4)).isFalse();
      player.setActiveItem(bread);

      assertThat(UseTimePort.current().setUseRemaining(player, 4)).isTrue();
      assertThat(UseTimePort.current().stampUseEffects(bread, 1.0D, true)).isTrue();

      assertThat(useTimes.useRemaining(player)).isEqualTo(4);
      assertThat(useTimes.stamp(bread)).isEqualTo(new FakeUseTimes.Stamp(1.0D, true));
      UseTimePort.current().clearUseEffects(bread);
      assertThat(useTimes.stamp(bread)).isNull();
    }
  }

  @Test
  void snapshotRoundTripKeepsStateAndUuidOnlyWhenFree() {
    try (FakeSnapshots snapshots = FakeSnapshots.install()) {
      FakeLiving wolf = world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(world, 1D, 61D, 1D)));
      wolf.setHealth(7.0D);
      wolf.setEquipment(EquipmentSlot.CHEST, FakeItem.of("wolf_armor"));

      byte[] bare = EntitySnapshotPort.current().capture(wolf, false);
      byte[] dressed = EntitySnapshotPort.current().capture(wolf, true);
      LivingRef clash = EntitySnapshotPort.current().spawn(bare, new Loc(world, 4D, 61D, 4D), true);
      wolf.remove();
      LivingRef back = EntitySnapshotPort.current().spawn(dressed, new Loc(world, 5D, 61D, 5D), true);

      assertThat(clash.uuid()).isNotEqualTo(wolf.uuid());
      assertThat(clash.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
      assertThat(back.uuid()).isEqualTo(wolf.uuid());
      assertThat(back.health()).isEqualTo(7.0D);
      assertThat(back.equipment(EquipmentSlot.CHEST).type()).isEqualTo(Id.minecraft("wolf_armor"));
      assertThat(EntitySnapshotPort.current().capture(player, true)).isNull();
      assertThat(snapshots.spawned()).containsExactly(clash, back);
    }
  }

  @Test
  void cloudsSpawnShrinkAndTakeWrites() {
    try (FakeClouds clouds = FakeClouds.install()) {
      PotionContents poison = PotionContents.of(Id.minecraft("poison"));
      CloudPort port = CloudPort.current();

      FakeEntity cloud = (FakeEntity) port.spawnCloud(new Loc(world, 2D, 61D, 2D), poison, 4.0D, 200, player);
      port.setRadius(cloud, 6.0D);
      port.setDurationTicks(cloud, 100);
      port.setRadiusPerTick(cloud, 0.01D);

      assertThat(cloud.responsibleEntity()).isSameAs(player);
      assertThat(port.radius(cloud)).isEqualTo(6.0D);
      assertThat(port.durationTicks(cloud)).isEqualTo(100);
      assertThat(clouds.radiusPerTick(cloud)).isEqualTo(0.01D);
      assertThat(port.contents(cloud)).isSameAs(poison);
      assertThat(port.radius(player)).isZero();
      assertThat(clouds.spawned()).containsExactly(cloud);
    }
  }

  @Test
  void itemComponentsStampBlockingAndLoadCrossbows() {
    try (FakeItemComponents components = FakeItemComponents.install()) {
      ItemComponentPort port = ItemComponentPort.current();
      ItemRef sword = FakeItem.of("iron_sword");
      ItemRef crossbow = FakeItem.of("crossbow");

      assertThat(port.blocksAttacks(sword, ItemComponentPort.BlocksAttacksSpec.SHIELD)).isTrue();
      assertThat(components.blocking(sword)).isEqualTo(ItemComponentPort.BlocksAttacksSpec.SHIELD);
      assertThat(port.blocksAttacks(sword, null)).isTrue();
      assertThat(components.blocking(sword)).isNull();

      assertThat(port.setChargedProjectiles(crossbow, List.of(FakeItem.of("arrow"), FakeItem.of("firework_rocket"))))
          .isTrue();
      assertThat(port.setChargedProjectiles(sword, List.of(FakeItem.of("arrow")))).isFalse();
      assertThat(port.chargedProjectiles(crossbow)).extracting(ItemRef::type)
          .containsExactly(Id.minecraft("arrow"), Id.minecraft("firework_rocket"));
      assertThat(port.chargedProjectiles(sword)).isEmpty();
    }
  }

  @Test
  void animalsBarterGenesZombificationAndStings() {
    FakeAnimals animals = new FakeAnimals().barter(FakeItem.of("ender_pearl"));
    FakeLiving piglin = world.add(new FakeLiving(Id.minecraft("piglin"), new Loc(world, 1D, 61D, 1D)));
    FakeLiving panda = world.add(new FakeLiving(Id.minecraft("panda"), new Loc(world, 2D, 61D, 2D)));
    FakeLiving bee = world.add(new FakeLiving(Id.minecraft("bee"), new Loc(world, 3D, 61D, 3D)));
    Random random = new Random(1L);

    assertThat(animals.rollBarter(piglin, FakeItem.of("gold_ingot"), random)).extracting(ItemRef::type)
        .containsExactly(Id.minecraft("ender_pearl"));
    assertThat(animals.rollBarter(piglin, FakeItem.of("iron_ingot"), random)).isEmpty();
    assertThat(animals.rollBarter(panda, FakeItem.of("gold_ingot"), random)).isEmpty();
    assertThat(animals.barterRolls()).containsExactly(piglin.uuid());

    animals.setPandaGenes(panda, Id.minecraft("lazy"), Id.minecraft("brown"));
    animals.setPandaGenes(bee, Id.minecraft("lazy"), Id.minecraft("brown"));
    animals.setImmuneToZombification(piglin, true);
    animals.setImmuneToZombification(bee, true);
    animals.setHasStung(bee, true);
    animals.setHasStung(piglin, true);

    assertThat(animals.pandaGenes(panda)).containsExactly(Id.minecraft("lazy"), Id.minecraft("brown"));
    assertThat(animals.pandaGenes(bee)).isEmpty();
    assertThat(animals.immuneToZombification(piglin)).isTrue();
    assertThat(animals.immuneToZombification(bee)).isFalse();
    assertThat(animals.hasStung(bee)).isTrue();
    assertThat(animals.hasStung(piglin)).isFalse();
  }
}
