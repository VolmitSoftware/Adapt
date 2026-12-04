package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;

/** A summon that raises nothing costs nothing; a raised servant never picks up loot. */
class TragoulServantSummonTest {
  private static final Id BONE = Id.minecraft("bone");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private TragoulSkeletalServant pack;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Necro", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTragOul.class));
    profile = adapt.join(player);
    pack = adaptation();
    profile.getData().getSkillLine("tragoul").setAdaptation(pack, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aSummonThatRaisesNothingKeepsTheBonesAndTheOldestServant() {
    ServantTestRaise.ServantTestMob oldest = ServantTestRaise.raise(pack, player, new Loc(world, 4.5D, 61D, 0.5D), 1200);
    ItemRef bone = platform.items().create(BONE, 16);
    player.holding(bone);
    player.setSneaking(true);

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, bone, null, null, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
    platform.scheduler().advance(2);

    assertThat(bones()).isEqualTo(16);
    assertThat(pack.servants(player.uuid())).containsExactly(oldest);
    assertThat(oldest.isValid()).isTrue();
  }

  @Test
  void aSummonWithTooFewBonesSaysHowManyItNeeds() {
    ItemRef bone = platform.items().create(BONE, 1);
    player.holding(bone);
    player.setSneaking(true);

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, bone, null, null, null,
        UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("bones"));
  }

  @Test
  void aSummonIntoAFreeSlotPaysXp() {
    FakeWorld spawning = skeletonWorld();
    player.moveTo(new Loc(spawning, 0.5D, 61D, 0.5D));

    summonWithBones();

    assertThat(pack.servants(player.uuid())).hasSize(1);
    assertThat(xp()).isGreaterThan(0D);
  }

  @Test
  void aSummonThatReplacesTheOldestServantPaysNoXp() {
    FakeWorld spawning = skeletonWorld();
    player.moveTo(new Loc(spawning, 0.5D, 61D, 0.5D));
    ServantTestRaise.ServantTestMob oldest = ServantTestRaise.raise(pack, player, new Loc(spawning, 4.5D, 61D, 0.5D), 1200);

    summonWithBones();

    assertThat(pack.servants(player.uuid())).hasSize(1).doesNotContain(oldest);
    assertThat(xp()).isZero();
  }

  @Test
  void aRaisedServantCannotPickUpItems() {
    FakeWorld spawning = spy(world);
    doAnswer(invocation -> {
      Loc at = invocation.getArgument(1);
      ServantTestRaise.ServantTestMob mob = new ServantTestRaise.ServantTestMob(Id.minecraft("skeleton"),
          new Loc(world, at.x(), at.y(), at.z()));
      mob.trait(EntityTrait.MONSTER);
      mob.trait(EntityTrait.UNDEAD);
      mob.setCanPickupItems(true);
      Consumer<EntityRef> prepare = invocation.getArgument(2);
      prepare.accept(mob);
      return world.add(mob);
    }).when(spawning).spawn(eq(Id.minecraft("skeleton")), any(Loc.class), any());

    MobRef servant = pack.raise(player, new Loc(spawning, 6.5D, 61D, 0.5D), 1, 1200);

    assertThat(servant).isNotNull();
    assertThat(servant.canPickupItems()).isFalse();
  }

  private void summonWithBones() {
    ItemRef bone = platform.items().create(BONE, 16);
    player.holding(bone);
    player.setSneaking(true);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, bone, null, null, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
    platform.scheduler().advance(2);
  }

  private double xp() {
    profile.getData().getSkillLine("tragoul").flushXpPool(null);
    return profile.getData().getSkillLine("tragoul").getXp();
  }

  private FakeWorld skeletonWorld() {
    FakeWorld spawning = spy(world);
    doAnswer(invocation -> {
      Loc at = invocation.getArgument(1);
      ServantTestRaise.ServantTestMob mob = new ServantTestRaise.ServantTestMob(Id.minecraft("skeleton"),
          new Loc(spawning, at.x(), at.y(), at.z()));
      mob.trait(EntityTrait.MONSTER);
      mob.trait(EntityTrait.UNDEAD);
      Consumer<EntityRef> prepare = invocation.getArgument(2);
      prepare.accept(mob);
      return world.add(mob);
    }).when(spawning).spawn(eq(Id.minecraft("skeleton")), any(Loc.class), any());
    return spawning;
  }

  private int bones() {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && BONE.equals(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }

  private TragoulSkeletalServant adaptation() {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("tragoul");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof TragoulSkeletalServant found) {
        return found;
      }
    }
    throw new IllegalStateException("Skeletal Servant is not registered");
  }
}
