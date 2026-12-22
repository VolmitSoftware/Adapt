package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Nether leading Hunter, third ability: Kindled Ramp carries Apex Predator stacks to the next burning creature. */
class KindledRampTest {
  @TempDir
  Path data;

  private NetherBench nether;
  private FakePlayer player;
  private ApexPredator apex;
  private FakeLiving dead;
  private FakeLiving next;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillHunter.class, "hunter");
    player = nether.bench.player;
    dead = nether.zombie(2.5D, 0.5D);
    next = nether.zombie(6.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  private void learn(int level) {
    nether.learn(AbilitySlot.THIRD, level, KindledRamp.class);
    apex = nether.bench.upgrade("hunter", ApexPredator.class, 3);
    apex.ramps.set(player.uuid(), dead.uuid(), 5, System.currentTimeMillis());
  }

  @Test
  void aKillCarriesTheStacksToTheNearestBurningHostile() {
    learn(1);
    next.setFireTicks(100);

    kill(dead);

    assertThat(stacks(next)).isEqualTo(3);
  }

  @Test
  void theShareKeptGrowsWithTheLevel() {
    learn(1);
    next.setFireTicks(100);
    kill(dead);
    assertThat(stacks(next)).isEqualTo(3);

    nether.learn(AbilitySlot.THIRD, 2, KindledRamp.class);
    apex.ramps.set(player.uuid(), dead.uuid(), 5, System.currentTimeMillis());
    dead.setHealth(20D);
    kill(dead);
    assertThat(stacks(next)).isEqualTo(4);

    nether.learn(AbilitySlot.THIRD, 3, KindledRamp.class);
    apex.ramps.set(player.uuid(), dead.uuid(), 5, System.currentTimeMillis());
    dead.setHealth(20D);
    kill(dead);
    assertThat(stacks(next)).isEqualTo(5);
  }

  @Test
  void aCreatureThatIsNotBurningTakesNothing() {
    learn(1);

    kill(dead);

    assertThat(stacks(next)).isZero();
  }

  @Test
  void aSearedCreatureCountsAsBurning() {
    KindledRamp ability = nether.learn(AbilitySlot.THIRD, 1, KindledRamp.class);
    apex = nether.bench.upgrade("hunter", ApexPredator.class, 3);
    apex.ramps.set(player.uuid(), dead.uuid(), 5, System.currentTimeMillis());
    art.arcane.adapt.content.mutation.pairs.NetherBurn.sear(ability, next, 1D, 100, player);

    kill(dead);

    assertThat(stacks(next)).isEqualTo(3);
  }

  @Test
  void aBurningCreatureBeyondTheRangeIsLeftAlone() {
    learn(1);
    FakeLiving far = nether.zombie(20.5D, 0.5D);
    far.setFireTicks(100);

    kill(dead);

    assertThat(stacks(far)).isZero();
  }

  @Test
  void aBurningVillagerIsNeverTheNextQuarry() {
    learn(1);
    FakeLiving villager = nether.mob("villager", 4.5D, 0.5D);
    villager.setFireTicks(100);

    kill(dead);

    assertThat(stacks(villager)).isZero();
  }

  @Test
  void aKillWithoutStacksCarriesNothing() {
    learn(1);
    apex.ramps.set(player.uuid(), dead.uuid(), 0, System.currentTimeMillis());
    next.setFireTicks(100);

    kill(dead);

    assertThat(stacks(next)).isZero();
  }

  private int stacks(LivingRef target) {
    return apex.ramps.stacks(player.uuid(), target.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }

  private void kill(FakeLiving victim) {
    victim.setHealth(0D);
    nether.bench.adapt.post(new EntityDeathEvent(victim, player, player, player, DamageCause.ENTITY_ATTACK, List.of(), 0));
  }
}
