package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterStruck;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Hunter, first ability: Wild Vigor turns Blood Frenzy's hunger cost into a meal. */
class WildVigorTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakePlayer player;
  private BloodFrenzy blood;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillHunter.class));
    player = bench.player;
    player.setFoodLevel(10);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("herbalism", "hunter", AbilitySlot.FIRST, level);
    blood = bench.upgrade("hunter", BloodFrenzy.class, 1);
  }

  private boolean frenzy() {
    return blood.frenzy(player, 0.5D, BloodFrenzy.Cause.ABILITY, true);
  }

  @Test
  void aFrenzyFeedsOneFoodAndGivesNoHungerAtLevelOne() {
    learn(1);

    boolean fired = frenzy();
    bench.advance(2);

    assertThat(fired).isTrue();
    assertThat(player.foodLevel()).isEqualTo(11);
    assertThat(player.hasEffect(HunterStruck.HUNGER)).isFalse();
  }

  @Test
  void levelThreeFeedsThreeFood() {
    learn(3);

    frenzy();

    assertThat(player.foodLevel()).isEqualTo(13);
  }

  @Test
  void aHitOnAnEmptyBarStillSetsOffTheFrenzyAndFeeds() {
    learn(1);
    player.setFoodLevel(0);
    HerbalismMob zombie = bench.world.add(new HerbalismMob(Id.minecraft("zombie"), new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(20D);
    bench.platform.host().track(zombie);

    bench.adapt.post(new EntityDamageByEntityEvent(player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));

    assertThat(blood.lastGrant(player)).isNotNull();
    assertThat(player.foodLevel()).isEqualTo(1);
  }

  @Test
  void anEmptyBarFrenzyGivesNoPoison() {
    learn(1);
    player.setFoodLevel(0);

    boolean fired = frenzy();
    bench.advance(2);

    assertThat(fired).isTrue();
    assertThat(player.hasEffect(HunterStruck.POISON)).isFalse();
    assertThat(player.hasEffect(HunterStruck.HUNGER)).isFalse();
  }

  @Test
  void foodComesAtMostOncePerSecond() throws ReflectiveOperationException {
    learn(1);
    Clock clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    BloodFrenzy.Cost cost = vigor();

    cost.fired(player, 1);
    cost.fired(player, 1);
    int within = player.foodLevel();
    clock.millis += 1_000L;
    cost.fired(player, 1);

    assertThat(within).isEqualTo(11);
    assertThat(player.foodLevel()).isEqualTo(12);
  }

  @Test
  void withoutTheAbilityTheFrenzyStillGivesHungerAndNoFood() {
    bench.kit.mutate("herbalism", "hunter");
    blood = bench.upgrade("hunter", BloodFrenzy.class, 1);

    frenzy();
    bench.advance(2);

    assertThat(player.hasEffect(HunterStruck.HUNGER)).isTrue();
    assertThat(player.foodLevel()).isEqualTo(10);
  }

  @Test
  void withoutBloodFrenzyTheCostIsLeftAlone() throws ReflectiveOperationException {
    bench.ability("herbalism", "hunter", AbilitySlot.FIRST, 1);

    assertThat(vigor().verdict(player)).isEqualTo(BloodFrenzy.Verdict.DEFAULT);
  }

  @SuppressWarnings("unchecked")
  private static BloodFrenzy.Cost vigor() throws ReflectiveOperationException {
    Field field = BloodFrenzy.class.getDeclaredField("COSTS");
    field.setAccessible(true);
    for (BloodFrenzy.Cost cost : (List<BloodFrenzy.Cost>) field.get(null)) {
      if (cost.getClass().getEnclosingClass() == WildVigor.class) {
        return cost;
      }
    }
    throw new AssertionError("Wild Vigor has no cost override");
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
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
