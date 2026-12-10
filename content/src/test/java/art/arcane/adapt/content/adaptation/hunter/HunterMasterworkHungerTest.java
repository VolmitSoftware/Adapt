package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** A masterworked Hunter's Struck boons cost the same Hunger, reserve and starving penalty as an unmasterworked one's. */
class HunterMasterworkHungerTest {
  private static final Id HUNGER = Id.minecraft("hunger");
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> hunter;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Hunter", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillHunter.class));
    profile = adapt.join(player);
    hunter = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("hunter");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(classes = {HunterInvis.class, HunterLuck.class, HunterJumpBoost.class, HunterRegen.class,
      HunterResistance.class, HunterSpeed.class, HunterStrength.class})
  void aMasterworkedBoonCostsHunger(Class<? extends Adaptation<?>> boon) {
    masterwork();
    learn(boon);
    player.setFoodLevel(20);

    adapt.post(hurt());
    platform.scheduler().advance(2);

    assertThat(player.hasEffect(HUNGER)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(classes = {HunterInvis.class, HunterLuck.class, HunterJumpBoost.class, HunterRegen.class,
      HunterResistance.class, HunterSpeed.class, HunterStrength.class})
  void aMasterworkedBoonPoisonsAStarvingHunter(Class<? extends Adaptation<?>> boon) {
    masterwork();
    learn(boon);
    player.setFoodLevel(0);

    adapt.post(hurt());
    platform.scheduler().advance(2);

    assertThat(player.hasEffect(POISON)).isTrue();
    assertThat(player.hasEffect(HUNGER)).isFalse();
  }

  @ParameterizedTest
  @MethodSource("boonStats")
  void theHungerReserveHoldsAMasterworkedBoonBack(Class<? extends Adaptation<?>> boon, String activations) {
    masterwork();
    Adaptation<?> adaptation = learn(boon);
    assertThat(PlayerPreferences.set(adaptation, profile, HunterPreferences.RESERVE, HunterPreferences.Reserve.FIFTEEN)).isTrue();
    player.setFoodLevel(10);

    adapt.post(hurt());
    platform.scheduler().advance(2);

    assertThat(player.effects()).isEmpty();
    assertThat(profile.getData().getStat(activations)).isZero();
  }

  static Stream<Arguments> boonStats() {
    return Stream.of(
        Arguments.of(HunterInvis.class, "hunter.invis.activations"),
        Arguments.of(HunterLuck.class, "hunter.luck.activations"),
        Arguments.of(HunterJumpBoost.class, "hunter.jump-boost.activations"),
        Arguments.of(HunterRegen.class, "hunter.regen.health-regened"),
        Arguments.of(HunterResistance.class, "hunter.resistance.activations"),
        Arguments.of(HunterSpeed.class, "hunter.speed.activations"),
        Arguments.of(HunterStrength.class, "hunter.strength.activations"));
  }

  @ParameterizedTest
  @ValueSource(classes = {HunterInvis.class, HunterLuck.class, HunterJumpBoost.class, HunterRegen.class,
      HunterResistance.class, HunterSpeed.class, HunterStrength.class})
  void aMasterworkedMaxLevelBoonCostsTheHungerOfThePlainMaxLevel(Class<? extends Adaptation<?>> boon) {
    EffectInstance plain = maxLevelPenalty(boon, 20, HUNGER, false);
    EffectInstance masterworked = maxLevelPenalty(boon, 20, HUNGER, true);

    assertThat(masterworked.amplifier()).isEqualTo(plain.amplifier());
    assertThat(masterworked.durationTicks()).isEqualTo(plain.durationTicks());
  }

  @ParameterizedTest
  @ValueSource(classes = {HunterInvis.class, HunterLuck.class, HunterJumpBoost.class, HunterRegen.class,
      HunterResistance.class, HunterSpeed.class, HunterStrength.class})
  void aMasterworkedMaxLevelBoonPoisonsAStarvingHunterAsHardAsThePlainMaxLevel(Class<? extends Adaptation<?>> boon) {
    EffectInstance plain = maxLevelPenalty(boon, 0, POISON, false);
    EffectInstance masterworked = maxLevelPenalty(boon, 0, POISON, true);

    assertThat(masterworked.amplifier()).isEqualTo(plain.amplifier());
    assertThat(masterworked.durationTicks()).isEqualTo(plain.durationTicks());
  }

  /** The penalty effect a fresh hunter at {@code boon}'s max level takes from one hit at {@code food}. */
  private EffectInstance maxLevelPenalty(Class<? extends Adaptation<?>> boon, int food, Id penalty, boolean masterworked) {
    adapt.close();
    platform = TestPlatform.builder(data.resolve(masterworked ? "masterworked" : "plain")).build();
    player = platform.player("Hunter", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillHunter.class));
    profile = adapt.join(player);
    hunter = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("hunter");
    if (masterworked) {
      masterwork();
    }
    Adaptation<?> adaptation = learn(boon);
    profile.getData().getSkillLine("hunter").setAdaptation(adaptation, adaptation.getMaxLevel());
    player.setFoodLevel(food);

    adapt.post(hurt());
    platform.scheduler().advance(2);

    EffectInstance effect = player.effect(penalty);
    assertThat(effect).isNotNull();
    return effect;
  }

  @Test
  void aMasterworkedKillBurstCostsHunger() {
    masterwork();
    learn(HunterSpeed.class);
    player.setFoodLevel(20);
    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), player.location().add(1D, 0D, 0D)));

    adapt.post(new EntityDeathEvent(zombie, player, player, player, DamageCause.ENTITY_ATTACK, List.of(), 0));
    platform.scheduler().advance(2);

    assertThat(profile.getData().getStat("hunter.speed.activations")).isEqualTo(1D);
    assertThat(player.hasEffect(HUNGER)).isTrue();
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("hunter");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), hunter)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }

  private Adaptation<?> learn(Class<? extends Adaptation<?>> type) {
    Adaptation<?> adaptation = hunter.getAdaptations().stream().filter(type::isInstance).findFirst().orElseThrow();
    profile.getData().getSkillLine("hunter").setAdaptation(adaptation, 1);
    return adaptation;
  }

  private EntityDamageEvent hurt() {
    return new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 4D, base -> base);
  }
}
