package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Ranged, third ability: Tipped Recovery tips a plain arrow when you shoot a monster your brew reached. */
class TippedRecoveryTest {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id TIPPED = Id.minecraft("tipped_arrow");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillRanged.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private TippedRecovery sure(int level) {
    bench.ability("brewing", "ranged", AbilitySlot.THIRD, level);
    TippedRecovery ability = bench.handler("brewing", "ranged", AbilitySlot.THIRD, TippedRecovery.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    return ability;
  }

  private ItemRef poison() {
    return BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison");
  }

  private void arrows(int count) {
    ItemRef stack = FakeItem.of("arrow");
    stack.setAmount(count);
    bench.player.inventory().addItem(stack);
  }

  @Test
  void anArrowIntoAMonsterYourSplashReachedTipsOnePlainArrowWithoutArrowRecovery() {
    sure(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    BrewTestKit.splash(bench, poison(), zombie.location(), zombie);
    arrows(4);

    shoot(zombie);

    assertThat(bench.count(TIPPED)).isEqualTo(1);
    assertThat(bench.count(ARROW)).isEqualTo(3);
  }

  @Test
  void oneSplashReachingTenMonstersTipsAtMostEightArrowsAtTheTopLevel() {
    sure(3);
    List<FakeLiving> pack = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      pack.add(MutationKit.zombie(bench.world, 4.5D + i, SignatureBench.Y, 0.5D));
    }
    BrewTestKit.splash(bench, poison(), pack.get(0).location(), pack.toArray(new LivingRef[0]));
    arrows(32);

    for (FakeLiving zombie : pack) {
      shoot(zombie);
      shoot(zombie);
    }

    assertThat(bench.count(TIPPED)).isEqualTo(8);
  }

  @Test
  void theFirstLevelTipsThreeArrowsPerBottle() {
    sure(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    BrewTestKit.splash(bench, poison(), zombie.location(), zombie);
    arrows(16);

    for (int i = 0; i < 6; i++) {
      shoot(zombie);
    }

    assertThat(bench.count(TIPPED)).isEqualTo(3);
  }

  @Test
  void aLingeringCloudReapplyingKeepsItsBottlesCount() {
    sure(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), zombie.location()));
    Brews.stampCloud(cloud, bench.player.uuid());
    arrows(16);

    for (int round = 0; round < 6; round++) {
      bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, Id.minecraft("poison"), List.of(), List.of(zombie)));
      shoot(zombie);
      bench.advance(20);
    }

    assertThat(bench.count(TIPPED)).isEqualTo(3);
  }

  @Test
  void aCloudKeepsItsCountWhileAnotherPotionHoldsItsMonster() {
    sure(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    FakeLiving other = MutationKit.zombie(bench.world, 12.5D, SignatureBench.Y, 0.5D);
    FakeEntity cloud = cloud(zombie.location());
    FakeEntity second = cloud(other.location());
    arrows(16);
    for (int i = 0; i < 3; i++) {
      bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, Id.minecraft("poison"), List.of(), List.of(zombie)));
      shoot(zombie);
    }

    BrewTestKit.splash(bench, poison(), zombie.location(), zombie);
    bench.adapt.post(new AreaEffectCloudApplyEvent(second, bench.player, Id.minecraft("poison"), List.of(), List.of(other)));
    bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, Id.minecraft("poison"), List.of(), List.of(zombie)));
    shoot(zombie);

    assertThat(bench.count(TIPPED)).isEqualTo(3);
  }

  private FakeEntity cloud(Loc at) {
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), at));
    Brews.stampCloud(cloud, bench.player.uuid());
    return cloud;
  }

  @Test
  void aSecondSplashStartsANewCount() {
    sure(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    arrows(16);
    BrewTestKit.splash(bench, poison(), zombie.location(), zombie);
    for (int i = 0; i < 4; i++) {
      shoot(zombie);
    }

    BrewTestKit.splash(bench, poison(), zombie.location(), zombie);
    shoot(zombie);

    assertThat(bench.count(TIPPED)).isEqualTo(4);
  }

  @Test
  void aDosedCowGivesNothing() {
    sure(3);
    FakeLiving cow = bench.world.add(new FakeLiving(Id.minecraft("cow"),
        new Loc(bench.world, 4.5D, SignatureBench.Y, 0.5D)));
    BrewTestKit.splash(bench, poison(), cow.location(), cow);
    arrows(4);

    shoot(cow);

    assertThat(bench.count(TIPPED)).isZero();
  }

  @Test
  void aDosedSpawnerZombieGivesNothing() {
    sure(3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    bench.adapt.post(new CreatureSpawnEvent(zombie, zombie.location(), CreatureSpawnEvent.Reason.SPAWNER));
    BrewTestKit.splash(bench, poison(), zombie.location(), zombie);
    arrows(4);

    shoot(zombie);

    assertThat(bench.count(TIPPED)).isZero();
  }

  @Test
  void aMonsterDosedByAnotherPlayersBrewGivesNothing() {
    sure(3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    ItemRef theirs = Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("poison"));
    Brews.stamp(theirs, UUID.randomUUID());
    BrewTestKit.splash(bench, theirs, zombie.location(), zombie);
    arrows(4);

    shoot(zombie);

    assertThat(bench.count(TIPPED)).isZero();
  }

  @Test
  void aDoseOlderThanThirtySecondsGivesNothing() {
    sure(3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    BrewTestKit.splash(bench, poison(), zombie.location(), zombie);
    arrows(4);
    bench.advance(601);

    shoot(zombie);

    assertThat(bench.count(TIPPED)).isZero();
  }

  @Test
  void anUndosedMonsterGivesNothing() {
    sure(3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    arrows(4);

    shoot(zombie);

    assertThat(bench.count(ARROW)).isEqualTo(4);
    assertThat(bench.count(TIPPED)).isZero();
  }

  @Test
  void noPlainArrowMisses() {
    TippedRecovery ability = sure(3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    BrewTestKit.splash(bench, poison(), zombie.location(), zombie);

    shoot(zombie);

    assertThat(bench.count(TIPPED)).isZero();
    assertThat(bench.ready(ability)).isTrue();
  }

  private void shoot(FakeLiving target) {
    FakeProjectile arrow = new FakeProjectile(ARROW, target.location());
    arrow.setShooter(bench.player);
    bench.adapt.post(new ProjectileHitEvent(arrow, target, null, null));
  }
}
