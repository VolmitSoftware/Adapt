package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Sneak Speed on a server without the sneaking speed attribute: movement speed, only while sneaking. */
class StealthSpeedSneakFallbackTest {
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private double walk;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Sneak", 0.5D, 61D, 0.5D);
    player.withoutAttributes(Attributes.SNEAKING_SPEED);
    player.setOnGround(true);
    adapt = TestAdapt.start(platform, List.of(SkillStealth.class));
    AdaptPlayer profile = adapt.join(player);
    StealthSpeed speed = adapt.core().getAdaptServer().getSkillRegistry().getSkill("stealth").getAdaptations().stream()
        .filter(StealthSpeed.class::isInstance).map(StealthSpeed.class::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("stealth").setAdaptation(speed, 3);
    walk = player.attributeValue(Attributes.MOVEMENT_SPEED);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void sneakingRaisesMovementSpeedAndUnsneakingRestoresIt() {
    sneak();
    assertThat(player.attributeValue(Attributes.MOVEMENT_SPEED)).isGreaterThan(walk);

    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));
    platform.scheduler().advance(10);

    assertThat(player.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(walk);
  }

  @Test
  void aSpeedPotionSurvivesSneakingAndStandingUp() {
    EffectInstance potion = EffectInstance.of(SPEED, 3600, 1);
    player.addEffect(potion);

    sneak();
    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));
    platform.scheduler().advance(10);

    assertThat(player.effect(SPEED)).isEqualTo(potion);
  }

  @Test
  void deathAndWorldChangeTakeTheBoostOff() {
    sneak();
    adapt.post(new PlayerDeathEvent(player, null, null, null, DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0,
        false, false, 0, 0, 0));
    platform.scheduler().advance(1);
    assertThat(player.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(walk);

    sneak();
    assertThat(player.attributeValue(Attributes.MOVEMENT_SPEED)).isGreaterThan(walk);
    adapt.post(new PlayerChangedWorldEvent(player, platform.world()));
    platform.scheduler().advance(1);
    assertThat(player.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(walk);
  }

  private void sneak() {
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    platform.scheduler().advance(10);
  }
}
