package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.hunter.HunterStruck;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Hunter leading Herbalism, third ability: Hunter's Larder pays Blood Frenzy in food and heals on the first meal. */
class HuntersLarderTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private BloodFrenzy blood;
  private FakePlayer player;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "herbalism", SkillHerbalism.class);
    player = hunter.bench.player;
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  private void learn() {
    hunter.learn(AbilitySlot.THIRD, 1);
    blood = hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    hunter.bench.upgrade("herbalism", IronStomach.class, 1);
  }

  private boolean frenzy() {
    return blood.frenzy(player, 0.5D, BloodFrenzy.Cause.ABILITY, true);
  }

  private void eat(String food) {
    hunter.bench.adapt.post(new PlayerItemConsumeEvent(player, FakeItem.of(food), Hand.MAIN_HAND, null));
  }

  @Test
  void aFrenzyCostsTwoFoodAndGivesNoHungerOrPoison() {
    learn();

    boolean fired = frenzy();
    hunter.bench.advance(2);

    assertThat(fired).isTrue();
    assertThat(player.foodLevel()).isEqualTo(18);
    assertThat(player.hasEffect(HunterStruck.HUNGER)).isFalse();
    assertThat(player.hasEffect(HunterStruck.POISON)).isFalse();
  }

  @Test
  void withoutTheAbilityTheFrenzyStillGivesHunger() {
    hunter.mutateOnly();
    blood = hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);

    boolean fired = frenzy();
    hunter.bench.advance(2);

    assertThat(fired).isTrue();
    assertThat(player.hasEffect(HunterStruck.HUNGER)).isTrue();
  }

  @Test
  void nothingFiresBelowTwoFood() {
    learn();
    player.setFoodLevel(1);

    boolean fired = frenzy();

    assertThat(fired).isFalse();
    assertThat(player.foodLevel()).isEqualTo(1);
    assertThat(player.hasEffect(HunterStruck.POISON)).isFalse();
  }

  @Test
  void anEmptyBarGivesNoPoisonEither() {
    learn();
    player.setFoodLevel(0);

    boolean fired = frenzy();

    assertThat(fired).isFalse();
    assertThat(player.hasEffect(HunterStruck.POISON)).isFalse();
  }

  @Test
  void aHitIronStomachAbsorbsStillSetsOffTheFrenzyAndCostsTwoFood() throws ReflectiveOperationException {
    learn();
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY);

    for (HerbalismHungerShield.AbsorbHook hook : absorbHooks()) {
      hook.absorbed(player, hit, 3D, 6D);
    }

    assertThat(blood.lastGrant(player)).isNotNull();
    assertThat(player.foodLevel()).isEqualTo(18);
    hunter.bench.advance(2);
    assertThat(player.hasEffect(HunterStruck.HUNGER)).isFalse();
  }

  @Test
  void aStruckHitWithIronStomachRunningPaysTheFrenzyInFood() {
    learn();
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);

    hunter.struckBy(zombie, 6D);
    hunter.bench.advance(2);

    assertThat(blood.lastGrant(player)).isNotNull();
    assertThat(player.foodLevel()).isEqualTo(18);
  }

  @SuppressWarnings("unchecked")
  private static List<HerbalismHungerShield.AbsorbHook> absorbHooks() throws ReflectiveOperationException {
    Field field = HerbalismHungerShield.class.getDeclaredField("ABSORB_HOOKS");
    field.setAccessible(true);
    return List.copyOf((List<HerbalismHungerShield.AbsorbHook>) field.get(null));
  }

  @Test
  void theFirstMealOfAFrenzyHealsOneHealthPerFoodAndTheSecondHealsNothing() {
    learn();
    frenzy();
    player.setHealth(8D);

    eat("bread");
    double afterFirst = player.health();
    eat("bread");

    assertThat(afterFirst).isCloseTo(13D, within(0.001D));
    assertThat(player.health()).isCloseTo(13D, within(0.001D));
  }

  @Test
  void theHealIsCappedAtSixHealth() {
    learn();
    frenzy();
    player.setHealth(4D);

    eat("cooked_beef");

    assertThat(player.health()).isCloseTo(10D, within(0.001D));
  }

  @Test
  void aRecentHitFromAPlayerCapsTheHealAtThree() {
    learn();
    FakePlayer rival = hunter.bench.world.add(new FakePlayer("Rival", new Loc(hunter.bench.world, 0.5D, 61D, 2.5D)));
    hunter.bench.adapt.post(new EntityDamageByEntityEvent(player, rival, rival, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
    frenzy();
    player.setHealth(4D);

    eat("cooked_beef");

    assertThat(player.health()).isCloseTo(7D, within(0.001D));
  }

  @Test
  void aMealOutsideAFrenzyHealsNothing() {
    learn();
    player.setHealth(8D);

    eat("bread");

    assertThat(player.health()).isCloseTo(8D, within(0.001D));
  }

  @Test
  void ironStomachsRepeatMealValueDoesNotAddToTheHeal() {
    learn();
    frenzy();
    player.setHealth(4D);
    player.setFoodLevel(10);

    eat("bread");
    hunter.bench.advance(5);

    assertThat(player.health()).isCloseTo(9D, within(0.001D));
  }
}
