package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** Nether leading Enchanting, third ability: Soulbrand bursts a kill's body in soul fire by the weapon's enchantments. */
class SoulbrandTest {
  @TempDir
  Path data;

  private NetherBench nether;
  private FakePlayer player;
  private FakeLiving victim;
  private FakeLiving beside;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillEnchanting.class, "enchanting");
    NetherBench.disable(Id.adapt("nether/magma_skin"));
    player = nether.bench.player;
    victim = nether.zombie(1.5D, 1.5D);
    beside = nether.zombie(2.5D, 1.5D);
    weapon(5, 2);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aKillWithinFiveSecondsOfAnEnchantedHitBursts() {
    nether.learn(AbilitySlot.THIRD, 1, Soulbrand.class);

    hit(victim);
    kill(victim);

    assertThat(beside.damageTaken()).isEqualTo(7D);
  }

  @Test
  void aKillWithoutAnEnchantedHitDoesNotBurst() {
    nether.learn(AbilitySlot.THIRD, 1, Soulbrand.class);
    player.holding(FakeItem.tool("iron_sword", 250));

    hit(victim);
    kill(victim);

    assertThat(beside.damageTaken()).isZero();
  }

  @Test
  void aKillAfterTheWindowDoesNotBurst() {
    Soulbrand ability = nether.learn(AbilitySlot.THIRD, 1, Soulbrand.class);
    ability.getConfig().windowMillis = -1L;

    hit(victim);
    kill(victim);

    assertThat(beside.damageTaken()).isZero();
  }

  @Test
  void theDamageIsTheEnchantmentTotalUpToTheCap() {
    nether.learn(AbilitySlot.THIRD, 1, Soulbrand.class);
    weapon(5, 5, 5, 5, 5);

    hit(victim);
    kill(victim);

    assertThat(beside.damageTaken()).isEqualTo(10D);
  }

  @Test
  void aHigherLevelRaisesTheCapAndTheRadius() {
    nether.learn(AbilitySlot.THIRD, 3, Soulbrand.class);
    FakeLiving far = nether.zombie(1.5D, 6D);
    weapon(5, 5, 5, 5, 5);

    hit(victim);
    kill(victim);

    assertThat(beside.damageTaken()).isEqualTo(18D);
    assertThat(far.damageTaken()).isEqualTo(18D);
  }

  @Test
  void aCreatureTheBurstReachesBurstsWhenItDiesAndOnlyOnce() {
    nether.learn(AbilitySlot.THIRD, 1, Soulbrand.class);
    FakeLiving third = nether.zombie(5.2D, 1.5D);

    hit(victim);
    kill(victim);
    assertThat(third.damageTaken()).isZero();
    kill(beside);
    nether.bench.advance(4);
    double afterFirst = third.damageTaken();
    kill(beside);
    nether.bench.advance(4);

    assertThat(afterFirst).isEqualTo(7D);
    assertThat(third.damageTaken()).isEqualTo(afterFirst);
  }

  @Test
  void noMoreThanSixBurstsLandInOneSecond() {
    nether.learn(AbilitySlot.THIRD, 1, Soulbrand.class);
    weapon(1);
    FakeLiving centre = nether.zombie(1.5D, 3D);
    FakeLiving[] crowd = new FakeLiving[8];
    for (int index = 0; index < crowd.length; index++) {
      crowd[index] = nether.zombie(1D + index * 0.2D, 1.5D);
      hit(crowd[index]);
    }

    for (FakeLiving dying : crowd) {
      kill(dying);
    }
    nether.bench.advance(6);

    assertThat(centre.damageTaken()).isEqualTo(6D);
  }

  @Test
  void aPlayerDoesNotBurstAndTakesHalfOfABurst() {
    nether.learn(AbilitySlot.THIRD, 1, Soulbrand.class);
    FakePlayer rival = nether.bench.platform.player("Rival", 2D, 61D, 1.5D);

    hit(rival);
    kill(rival);
    assertThat(beside.damageTaken()).isZero();
    rival.setHealth(20D);

    hit(victim);
    kill(victim);

    assertThat(rival.damageTaken()).isEqualTo(3.5D);
  }

  private void weapon(int... levels) {
    FakeItem sword = FakeItem.tool("iron_sword", 250);
    String[] names = {"sharpness", "fire_aspect", "unbreaking", "looting", "knockback"};
    for (int index = 0; index < levels.length; index++) {
      sword.enchant(names[index], levels[index]);
    }
    player.holding(sword);
  }

  private void hit(FakeLiving target) {
    nether.bench.kit.hit(player, target, 1D, false);
  }

  private void kill(FakeLiving dying) {
    dying.setDead(true);
    nether.bench.adapt.post(new EntityDeathEvent(dying, player, player, player, DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
  }
}
