package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Herbalism, second ability: Bramble Ground roots hostile creatures standing on or by plants. */
class BrambleGroundTest {
  private static final int Y = 60;

  @TempDir
  Path data;

  private HunterBench hunter;
  private HunterBench.Clock clock;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "herbalism", SkillHerbalism.class);
    clock = hunter.clock();
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  private void learn(int level) {
    hunter.learn(AbilitySlot.SECOND, level);
    hunter.bench.upgrade("herbalism", Wildgrowth.class, 1);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  private void grass(int x, int z) {
    hunter.bench.world.set(x, Y, z, "grass_block");
  }

  private void tick() {
    hunter.tick(AbilitySlot.SECOND);
  }

  @Test
  void aHostileOnGrassWithinReachIsRootedAndPutOnTheBloodTrail() {
    learn(1);
    grass(0, 3);
    HunterMob zombie = hunter.zombie(0.5D, 3.5D);

    tick();

    assertThat(Roots.rooted(zombie)).isTrue();
    assertThat(HunterKit.trailed(hunter.bench.player, zombie)).isTrue();
  }

  @Test
  void aHostileOnStoneIsNotRooted() {
    learn(1);
    hunter.bench.world.set(0, Y, 3, "stone");
    HunterMob zombie = hunter.zombie(0.5D, 3.5D);

    tick();

    assertThat(Roots.rooted(zombie)).isFalse();
  }

  @Test
  void aHostileBesideAFlowerIsRooted() {
    learn(1);
    hunter.bench.world.set(0, Y, 3, "stone");
    hunter.bench.world.set(1, Y + 1, 3, "poppy");
    HunterMob zombie = hunter.zombie(0.5D, 3.5D);

    tick();

    assertThat(Roots.rooted(zombie)).isTrue();
  }

  @Test
  void aLevelChangeWidensTheReachAndLengthensTheRoot() {
    learn(1);
    grass(0, 9);
    HunterMob far = hunter.zombie(0.5D, 9.5D);
    tick();
    boolean freeAtLevelOne = !Roots.rooted(far);

    hunter.relearn(AbilitySlot.SECOND, 3);
    clock.advance(2_100L);
    tick();
    hunter.bench.advance(40);

    assertThat(freeAtLevelOne).isTrue();
    assertThat(Roots.rooted(far)).isTrue();
  }

  @Test
  void aCreatureIsCaughtOnceEveryEightSeconds() {
    learn(1);
    grass(0, 3);
    HunterMob zombie = hunter.zombie(0.5D, 3.5D);
    tick();
    Roots.release(zombie);

    clock.advance(2_100L);
    tick();
    boolean freeAfterTwoSeconds = !Roots.rooted(zombie);
    clock.advance(6_000L);
    tick();

    assertThat(freeAfterTwoSeconds).isTrue();
    assertThat(Roots.rooted(zombie)).isTrue();
  }

  @Test
  void aPulseRootsAtMostSixCreatures() {
    learn(1);
    HunterMob[] mobs = new HunterMob[8];
    for (int i = 0; i < mobs.length; i++) {
      grass(i - 4, 3);
      mobs[i] = hunter.zombie(i - 3.5D, 3.5D);
    }

    tick();

    int rooted = 0;
    for (HunterMob mob : mobs) {
      rooted += Roots.rooted(mob) ? 1 : 0;
    }
    assertThat(rooted).isEqualTo(6);
  }

  @Test
  void playersPetsAndBossesAreNeverRooted() {
    learn(1);
    grass(0, 3);
    grass(1, 3);
    grass(2, 3);
    FakePlayer rival = hunter.bench.world.add(new FakePlayer("Rival", new Loc(hunter.bench.world, 0.5D, 61D, 3.5D)));
    HunterMob wolf = hunter.pet(1.5D, 3.5D);
    HunterMob warden = hunter.mob("warden", 2.5D, 3.5D, EntityTrait.MONSTER);

    tick();

    assertThat(Roots.rooted(rival)).isFalse();
    assertThat(Roots.rooted(wolf)).isFalse();
    assertThat(Roots.rooted(warden)).isFalse();
  }

  @Test
  void nothingHappensWithoutWildgrowth() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    grass(0, 3);
    HunterMob zombie = hunter.zombie(0.5D, 3.5D);

    tick();

    assertThat(Roots.rooted(zombie)).isFalse();
  }

  @Test
  void aHitOnARootedCreatureAddsAnExtraApexStack() {
    learn(1);
    ApexPredator apex = hunter.bench.upgrade("hunter", ApexPredator.class, 1);
    grass(0, 3);
    HunterMob held = hunter.zombie(0.5D, 3.5D);
    HunterMob free = hunter.zombie(-3.5D, -6.5D);
    tick();

    hunter.hit(held, 1D);
    hunter.hit(held, 1D);
    int heldStacks = apex.ramps.stacks(hunter.bench.player.uuid(), held.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
    hunter.hit(free, 1D);
    hunter.hit(free, 1D);
    int freeStacks = apex.ramps.stacks(hunter.bench.player.uuid(), free.uuid(), apex.getDecayMillis(), System.currentTimeMillis());

    assertThat(heldStacks).isEqualTo(freeStacks + 1);
  }
}
