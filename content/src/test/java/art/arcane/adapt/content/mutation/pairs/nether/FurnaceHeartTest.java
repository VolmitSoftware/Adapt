package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class FurnaceHeartTest {
  @TempDir
  Path data;

  private NetherBench nether;
  private NetherGolems golems;
  private NetherMob golem;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillGolemancy.class, "golemancy");
    golems = new NetherGolems(nether);
    golem = golems.golem(3D);
    golem.setHealth(5D);
  }

  @AfterEach
  void stop() {
    golems.close();
    nether.close();
  }

  @Test
  void aKillingHitIsCancelledOnceAndTheGolemReturnsWithAShareOfItsHealth() {
    nether.learn(AbilitySlot.THIRD, 1, FurnaceHeart.class);

    EntityDamageEvent first = lethal();
    golem.setHealth(5D);
    EntityDamageEvent second = lethal();

    assertThat(first.isCancelled()).isTrue();
    assertThat(golem.health()).isCloseTo(5D, within(1.0E-9D));
    assertThat(second.isCancelled()).isFalse();
  }

  @Test
  void theReturnHealthGrowsWithLevel() {
    nether.learn(AbilitySlot.THIRD, 3, FurnaceHeart.class);

    lethal();

    assertThat(golem.health()).isCloseTo(golem.maxHealth() * 0.5D, within(1.0E-9D));
  }

  @Test
  void theCooldownIsPerGolemAndKeptInItsData() {
    nether.learn(AbilitySlot.THIRD, 1, FurnaceHeart.class);
    NetherMob other = golems.golem(4D);
    other.setHealth(5D);

    lethal();

    assertThat(golem.data().get(FurnaceHeart.LAST_SAVE)).isNotNull();
    assertThat(lethal().isCancelled()).isFalse();
    assertThat(hit(other).isCancelled()).isTrue();
  }

  @Test
  void anOldSaveStampDoesNotBlockTheNextOne() {
    nether.learn(AbilitySlot.THIRD, 3, FurnaceHeart.class);
    golem.data().set(FurnaceHeart.LAST_SAVE, System.currentTimeMillis() - 3L * 60L * 1000L - 1000L);

    assertThat(lethal().isCancelled()).isTrue();
  }

  @Test
  void aHitThatDoesNotKillOrIsNotYoursIsLeftAlone() {
    nether.learn(AbilitySlot.THIRD, 1, FurnaceHeart.class);
    golem.setHealth(20D);
    NetherMob stranger = nether.bench.world.add(new NetherMob(Id.minecraft("iron_golem"), golem.location().add(3D, 0D, 0D)));
    stranger.setHealth(5D);

    assertThat(hit(golem, 3D).isCancelled()).isFalse();
    assertThat(hit(stranger, 30D).isCancelled()).isFalse();
  }

  @Test
  void theEruptionHurtsAndSearsHostilesInRangeButSparesVillagersAndPets() {
    nether.learn(AbilitySlot.THIRD, 1, FurnaceHeart.class);
    FakeLiving piglin = nether.mob("piglin", 4D, 0.5D);
    piglin.trait(EntityTrait.ENEMY);
    FakeLiving far = nether.zombie(20D, 0.5D);
    FakeLiving villager = nether.mob("villager", 3.5D, 1D);

    lethal();

    assertThat(piglin.damageTaken()).isGreaterThan(0D);
    assertThat(far.damageTaken()).isZero();
    assertThat(villager.damageTaken()).isZero();
    assertThat(nether.bench.player.damageTaken()).isZero();
  }

  @Test
  void aPlayerTakesOnlyTheirShareOfTheEruption() {
    nether.learn(AbilitySlot.THIRD, 3, FurnaceHeart.class);
    FakePlayer other = nether.bench.platform.player("Other", 3.5D, SignatureBench.Y, 0.5D);

    lethal();

    assertThat(other.damageTaken()).isBetween(0.1D, 5.5D);
  }

  @Test
  void commandsAndTheVoidStillKillTheGolem() {
    nether.learn(AbilitySlot.THIRD, 3, FurnaceHeart.class);

    EntityDamageEvent kill = nether.bench.adapt.post(new EntityDamageEvent(golem, DamageCause.KILL, Id.minecraft("generic_kill"),
        1000D, FinalDamage.IDENTITY));

    assertThat(kill.isCancelled()).isFalse();
  }

  private EntityDamageEvent lethal() {
    return hit(golem);
  }

  private EntityDamageEvent hit(NetherMob target) {
    return hit(target, 30D);
  }

  private EntityDamageEvent hit(NetherMob target, double damage) {
    return nether.bench.adapt.post(new EntityDamageEvent(target, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage,
        FinalDamage.IDENTITY));
  }
}
