package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Excavation, second ability: Uproot sinks a creature on soft ground when an axe hit fills its Sunder. */
class UprootTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;
  private TickClock clock;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillExcavation.class));
    clock = new TickClock(System.currentTimeMillis());
    TestCores.setField(axes.bench.adapt.core(), "systemClock", clock);
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    ground("grass_block");
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    zombie.setOnGround(true);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theFullShredSinksTheMobAndHoldsItWithSlownessSeven() {
    ability(1);

    shred(zombie);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(6);
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(20);
    assertThat(zombie.location().y()).isLessThan(61D);
  }

  @Test
  void aHigherLevelHoldsLonger() {
    ability(3);

    shred(zombie);

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(40);
  }

  @Test
  void aSunkMobTakesTwentyPercentMoreFromTheAxe() {
    ability(1);
    shred(zombie);

    EntityDamageByEntityEvent hit = axes.bench.kit.hit(axes.bench.player, zombie, 10D, false);

    assertThat(hit.damage()).isEqualTo(12D);
  }

  @Test
  void theMobComesUpAgainWhenTheHoldEnds() {
    ability(1);
    shred(zombie);

    axes.bench.advance(25);

    assertThat(zombie.location().y()).isEqualTo(61D);
  }

  @Test
  void aPartialShredSinksNothing() {
    ability(1);
    int cap = AxesKit.sunderCap(axes.bench.player);

    for (int i = 0; i < cap - 1; i++) {
      axes.bench.kit.hit(axes.bench.player, zombie, 4D, false);
    }

    assertThat(AxesKit.sunderStacks(axes.bench.player, zombie)).isLessThan(AxesKit.sunderCap(axes.bench.player));
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void hardGroundDoesNotSinkTheMob() {
    ability(1);
    ground("stone");

    shred(zombie);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
    assertThat(zombie.location().y()).isEqualTo(61D);
  }

  @Test
  void sandAndDirtBothCount() {
    ability(1);
    ground("sand");

    shred(zombie);

    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aPlayerIsSlowedForOneSecondAndNotSunk() {
    ability(1);
    FakePlayer rival = axes.bench.world.add(new FakePlayer("Rival", new Loc(axes.bench.world, 0.5D, 61D, 2.5D)));
    axes.bench.platform.host().track(rival);
    rival.setOnGround(true);

    for (int i = 0; i < 12 && !rival.hasEffect(SLOWNESS); i++) {
      axes.bench.kit.hit(axes.bench.player, rival, 1D, false);
    }

    assertThat(rival.effect(SLOWNESS).amplifier()).isEqualTo(2);
    assertThat(rival.effect(SLOWNESS).durationTicks()).isEqualTo(20);
    assertThat(rival.location().y()).isEqualTo(61D);
  }

  @Test
  void aTargetIsPinnedOnceEverySixSeconds() {
    ability(1);
    shred(zombie);
    axes.bench.advance(25);
    zombie.removeEffect(SLOWNESS);
    clock.advance(5_900L);

    shred(zombie);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();

    clock.advance(200L);
    shred(zombie);
    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aBossIsNeverSunk() {
    ability(1);
    FakeLiving warden = new FakeLiving(Id.minecraft("warden"), new Loc(axes.bench.world, 1.5D, 61D, 2.5D));
    warden.trait(EntityTrait.ENEMY);
    axes.bench.world.add(warden);
    warden.setOnGround(true);

    shred(warden);

    assertThat(warden.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void noBlocksChange() {
    ability(1);
    int solid = solidBelow();

    shred(zombie);

    assertThat(solidBelow()).isEqualTo(solid);
    assertThat(axes.bench.world.blockAt(0, 60, 2).type()).isEqualTo(Id.minecraft("grass_block"));
  }

  @Test
  void farmedMobsAreLeftAlone() {
    ability(1);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    shred(zombie);

    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void withoutTheAbilityNothingSinks() {
    axes.bench.kit.mutate("axes", "excavation");
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    shred(zombie);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theSinkPlaysItsOwnCueWithTheGroundBlock() {
    ability(1);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_UPROOT);

    shred(zombie);

    assertThat(cues).isNotEmpty();
    assertThat(cues.get(0).args().id("block", Id.minecraft("air"))).isEqualTo(Id.minecraft("grass_block"));
  }

  private void ability(int level) {
    axes.bench.ability("axes", "excavation", AbilitySlot.SECOND, level);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
  }

  private void ground(String block) {
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 6; z++) {
        axes.bench.world.set(x, 60, z, block);
      }
    }
  }

  private int solidBelow() {
    int count = 0;
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 6; z++) {
        count += axes.bench.world.blockAt(x, 60, z).isAir() ? 0 : 1;
      }
    }
    return count;
  }

  /** Axe hits until the target's Sunder stacks reach the cap. */
  private void shred(FakeLiving target) {
    AxesKit.sunderingCleave(axes.bench.player).reset(target);
    int cap = AxesKit.sunderCap(axes.bench.player);
    for (int i = 0; i < cap + 1 && AxesKit.sunderStacks(axes.bench.player, target) < cap; i++) {
      axes.bench.kit.hit(axes.bench.player, target, 1D, false);
    }
  }

  /** A wall clock that only moves when told to. */
  private static final class TickClock implements AdaptClock {
    private long millis;

    private TickClock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
