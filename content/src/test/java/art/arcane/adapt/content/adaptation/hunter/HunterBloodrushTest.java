package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HunterBloodrushTest {
  private static final Id RESISTANCE = Id.minecraft("resistance");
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
    hunter = art.arcane.adapt.AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("hunter");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aHitTakenRaisesAMasterworkedBoonOneLevel() {
    masterwork();
    Adaptation<?> resistance = learn(HunterResistance.class, 1);

    adapt.post(hurt());

    assertThat(player.effect(RESISTANCE).amplifier()).isEqualTo(resistance.getActiveLevel(player));
  }

  @Test
  void bloodrushStopsAtTwoLevels() {
    masterwork();

    adapt.post(hurt());
    adapt.post(hurt());
    adapt.post(hurt());

    assertThat(((SkillHunter) hunter).bloodrush(player)).isEqualTo(2);
  }

  @Test
  void aHitTakenRaisesNothingWithoutMasterwork() {
    learn(HunterResistance.class, 1);

    adapt.post(hurt());

    assertThat(player.effect(RESISTANCE).amplifier()).isZero();
    assertThat(((SkillHunter) hunter).bloodrush(player)).isZero();
  }

  @Test
  void aMasterworkedStruckBoonCostsNoHunger() {
    masterwork();
    learn(HunterResistance.class, 1);

    adapt.post(hurt());
    platform.scheduler().advance(2);

    assertThat(player.hasEffect(RESISTANCE)).isTrue();
    assertThat(player.hasEffect(HUNGER)).isFalse();
  }

  @Test
  void aMasterworkedStruckBoonNeverPoisonsAStarvingHunter() {
    masterwork();
    learn(HunterResistance.class, 1);
    player.setFoodLevel(0);

    adapt.post(hurt());
    platform.scheduler().advance(2);

    assertThat(player.hasEffect(RESISTANCE)).isTrue();
    assertThat(player.hasEffect(POISON)).isFalse();
  }

  @Test
  void anUnmasterworkEndsTheBloodrush() {
    masterwork();
    adapt.post(hurt());

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), SkillHunter.ID)).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);

    assertThat(((SkillHunter) hunter).bloodrush(player)).isZero();
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("hunter");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), hunter)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }

  private <A extends Adaptation<?>> Adaptation<?> learn(Class<A> type, int level) {
    Adaptation<?> adaptation = hunter.getAdaptations().stream().filter(type::isInstance).findFirst().orElseThrow();
    profile.getData().getSkillLine("hunter").setAdaptation(adaptation, level);
    return adaptation;
  }

  private EntityDamageEvent hurt() {
    return new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 4D, base -> base);
  }
}
