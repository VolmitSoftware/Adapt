package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pickaxes leading Trag'oul, third ability: Grave Robber drops a bone globe from undead killed with a pickaxe. */
class GraveRobberTest {
  private static final Id GLOBE = Id.minecraft("snowball");

  @TempDir
  Path data;

  private SignatureBench bench;
  private final TragoulSkeletalServant servants = mock(TragoulSkeletalServant.class);
  private final List<MobRef> recruits = new ArrayList<>();
  private MockedStatic<PairAbility> owned;

  @BeforeEach
  void start() throws ReflectiveOperationException {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillTragOul.class));
    bench.kit.mutate("pickaxe", "tragoul");
    PickaxeKit.pickaxe(bench);
    silenceBoneHarvestsOwnRoll();
    when(servants.isEnabled()).thenReturn(true);
    when(servants.servants(bench.player.uuid())).thenReturn(recruits);
    when(servants.raiseExtra(eq(bench.player), any(Loc.class), anyInt())).thenAnswer(invocation -> {
      PickaxeMob recruit = new PickaxeMob(Id.minecraft("skeleton"), invocation.getArgument(1));
      recruits.add(recruit);
      return bench.world.add(recruit);
    });
    owned = mockStatic(PairAbility.class, CALLS_REAL_METHODS);
    owned.when(() -> PairAbility.owned(eq(TragoulSkeletalServant.ID), eq(TragoulSkeletalServant.class))).thenReturn(servants);
  }

  @AfterEach
  void stop() {
    owned.close();
    bench.close();
  }

  @Test
  void aKillRaisesARecruitAtTheFallenMobWithoutNeedingAGlobeRoll() {
    certain(3);
    GraveRobber.Config config = bench.handler("pickaxe", "tragoul", AbilitySlot.THIRD, GraveRobber.class).getConfig();
    config.chanceByLevel = new double[]{0D, 0D, 0D};
    FakeLiving victim = zombie();

    PickaxeKit.kill(bench, victim);

    assertThat(bench.count(GLOBE)).isZero();
    assertThat(recruits).hasSize(1);
    verify(servants).raiseExtra(bench.player, victim.location(), 1200);
  }

  @Test
  void theCapCountsOnlyRecruitsAndRecoversWhenOneLeavesThePack() {
    certain(1);
    GraveRobber ability = bench.handler("pickaxe", "tragoul", AbilitySlot.THIRD, GraveRobber.class);
    recruits.add(new PickaxeMob(Id.minecraft("skeleton"), bench.player.location()));
    Loc at = zombie().location();
    assertThat(ability.raise(bench.player, at, 1)).isTrue();
    assertThat(ability.raise(bench.player, at, 1)).isTrue();
    assertThat(ability.raise(bench.player, at, 1)).isFalse();
    assertThat(recruits).hasSize(3);
    recruits.remove(1);
    assertThat(ability.raise(bench.player, at, 1)).isTrue();
    assertThat(recruits).hasSize(3);
    verify(servants, times(3)).raiseExtra(eq(bench.player), any(Loc.class), eq(600));
  }

  @Test
  void aDisabledServantSkillLeavesTheGlobeIntact() {
    certain(3);
    when(servants.isEnabled()).thenReturn(false);

    PickaxeKit.kill(bench, zombie());

    assertThat(recruits).isEmpty();
    assertThat(bench.count(GLOBE)).isEqualTo(1);
  }

  @Test
  void aPickaxeKillOfAZombieDropsABoneGlobeAtTheTopLevelOdds() {
    certain(3);

    PickaxeKit.kill(bench, zombie());

    assertThat(bench.count(GLOBE)).isEqualTo(1);
  }

  @Test
  void theGlobePaysBoneHarvestsBuffWhenPickedUp() {
    certain(3);

    PickaxeKit.kill(bench, zombie());
    FakeItemEntity globe = bench.world.items().stream()
        .filter((FakeItemEntity item) -> item.isValid() && item.item().type().equals(GLOBE)).findFirst().orElseThrow();
    double speed = bench.player.attributeValue(Attributes.MOVEMENT_SPEED);
    double jump = bench.player.attributeValue(Attributes.JUMP_STRENGTH);
    EntityPickupItemEvent pickup = bench.adapt.post(new EntityPickupItemEvent(bench.player, globe, 0));

    assertThat(pickup.isCancelled()).isTrue();
    assertThat(globe.isValid()).isFalse();
    boolean buffed = !bench.player.effects().isEmpty()
        || bench.player.attributeValue(Attributes.MOVEMENT_SPEED) > speed
        || bench.player.attributeValue(Attributes.JUMP_STRENGTH) > jump;
    assertThat(buffed).as("a bone buff: a potion effect, or the speed or jump attribute boost").isTrue();
  }

  @Test
  void aSwordKillDropsNoExtraGlobe() {
    certain(3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    PickaxeKit.kill(bench, zombie());

    assertThat(bench.count(GLOBE)).isZero();
    assertThat(recruits).isEmpty();
  }

  @Test
  void aSpiderKillDropsNoGlobe() {
    certain(3);
    FakeLiving spider = new FakeLiving(Id.minecraft("spider"), new Loc(bench.world, 2D, 61D, 2D));
    spider.trait(EntityTrait.MONSTER);
    spider.trait(EntityTrait.ENEMY);

    PickaxeKit.kill(bench, bench.world.add(spider));

    assertThat(bench.count(GLOBE)).isZero();
    assertThat(recruits).isEmpty();
  }

  @Test
  void aSpawnerSkeletonDropsNoGlobe() {
    certain(3);
    FakeLiving skeleton = new FakeLiving(Id.minecraft("skeleton"), new Loc(bench.world, 2D, 61D, 2D));
    skeleton.trait(EntityTrait.MONSTER);
    skeleton.trait(EntityTrait.UNDEAD);
    MobOrigin.record(bench.world.add(skeleton), CreatureSpawnEvent.Reason.SPAWNER);

    PickaxeKit.kill(bench, skeleton);

    assertThat(bench.count(GLOBE)).isZero();
    assertThat(recruits).isEmpty();
  }

  @Test
  void aSecondKillInsideTheCooldownDropsNothing() {
    certain(3);

    PickaxeKit.kill(bench, zombie());
    PickaxeKit.kill(bench, zombie());

    assertThat(bench.count(GLOBE)).isEqualTo(1);
  }

  @Test
  void aSkullBrokenWithAPickaxeDropsNoGlobe() {
    certain(3);

    bench.breakBlock(bench.world.set(2, 60, 2, "skeleton_skull").blockAt(2, 60, 2));

    assertThat(bench.count(GLOBE)).isZero();
    assertThat(recruits).isEmpty();
  }

  /** Learns the ability at {@code level} with its globe chance set to always, so a miss is the trigger's doing. */
  private void certain(int level) {
    bench.kit.learn("pickaxe", "tragoul", AbilitySlot.THIRD, level);
    bench.handler("pickaxe", "tragoul", AbilitySlot.THIRD, GraveRobber.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};
  }

  private FakeLiving zombie() {
    return MutationKit.zombie(bench.world, 2D, 61D, 2D);
  }

  /** Bone Harvest rolls its own globe on every kill; at zero chance only Grave Robber's globe is counted. */
  private void silenceBoneHarvestsOwnRoll() throws ReflectiveOperationException {
    TragoulBoneHarvest harvest = (TragoulBoneHarvest) bench.registry.getAdaptation(TragoulBoneHarvest.ID);
    Object config = harvest.getConfig();
    Field max = config.getClass().getDeclaredField("maxGlobeChance");
    max.setAccessible(true);
    max.setDouble(config, 0D);
  }
}
