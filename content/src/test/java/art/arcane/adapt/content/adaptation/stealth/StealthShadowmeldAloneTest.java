package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Shadowmeld tracks detection by itself; learning it does not hand out Silent Step's own effects. */
class StealthShadowmeldAloneTest {
  private static final Id DARKNESS = Id.minecraft("darkness");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> stealth;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Shade", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillStealth.class));
    profile = adapt.join(player);
    stealth = adapt.core().getAdaptServer().getSkillRegistry().getSkill("stealth");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void shadowmeldAloneMeldsAfterSneakingUnseen() {
    StealthShadowmeld meld = learn(StealthShadowmeld.class, 1);
    meld.getConfig().meldDelayStartMillis = 500L;
    meld.getConfig().meldDelayEndMillis = 500L;

    sneak();
    adapt.awaitTicks(() -> StealthShadowmeld.isMelded(player), 8_000L);

    assertThat(StealthShadowmeld.isMelded(player)).isTrue();
    assertThat(StealthFx.veiled(player)).isTrue();
  }

  @Test
  void shadowmeldAloneGrantsNoneOfSilentStepsOwnEffects() {
    StealthShadowmeld meld = learn(StealthShadowmeld.class, 1);
    meld.getConfig().meldDelayStartMillis = 60_000L;
    meld.getConfig().meldDelayEndMillis = 60_000L;
    StealthCore core = core();
    player.setAttributeBase(Attributes.SAFE_FALL_DISTANCE, 3D);
    StealthRewardGuardsTest.TestMob zombie = turnedAwayZombie();

    sneak();
    adapt.awaitTicks(() -> core.isCurrentlyUndetected(player), 5_000L);

    assertThat(core.isCurrentlyUndetected(player)).isTrue();
    assertThat(player.attributeValue(Attributes.SAFE_FALL_DISTANCE)).isEqualTo(3D);
    assertThat(player.effect(DARKNESS)).isNull();
    assertThat(adapt.post(new EntityTargetEvent(zombie, player, EntityTargetEvent.Reason.CLOSEST_PLAYER))
        .isCancelled()).isFalse();
  }

  @Test
  void silentStepStillShieldsAndSoftensFallsOnTheSameSetup() {
    learn(StealthCore.class, 1);
    StealthCore core = core();
    player.setAttributeBase(Attributes.SAFE_FALL_DISTANCE, 3D);
    StealthRewardGuardsTest.TestMob zombie = turnedAwayZombie();

    sneak();
    adapt.awaitTicks(() -> core.isCurrentlyUndetected(player), 5_000L);

    assertThat(core.isCurrentlyUndetected(player)).isTrue();
    assertThat(player.attributeValue(Attributes.SAFE_FALL_DISTANCE)).isGreaterThan(3D);
    assertThat(player.effect(DARKNESS)).isNull();
    assertThat(adapt.post(new EntityTargetEvent(zombie, player, EntityTargetEvent.Reason.CLOSEST_PLAYER))
        .isCancelled()).isTrue();
  }

  @Test
  void serversCanOptIntoTheVanillaDarknessFallback() {
    StealthCore core = learn(StealthCore.class, 1);
    core.getConfig().darknessWhileHidden = true;
    sneak();
    adapt.awaitTicks(() -> player.hasEffect(DARKNESS), 5_000L);
    assertThat(player.hasEffect(DARKNESS)).isTrue();
    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));
    adapt.awaitTicks(() -> !player.hasEffect(DARKNESS), 5_000L);
    assertThat(player.hasEffect(DARKNESS)).isFalse();
  }

  private StealthRewardGuardsTest.TestMob turnedAwayZombie() {
    StealthRewardGuardsTest.TestMob mob = world.add(new StealthRewardGuardsTest.TestMob(Id.minecraft("zombie"),
        new Loc(world, 3.5D, 61D, 0.5D, -90F, 0F)));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    return mob;
  }

  private void sneak() {
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
  }

  private StealthCore core() {
    return StealthCore.of(stealth);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = stealth.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("stealth").setAdaptation(adaptation, level);
    return adaptation;
  }
}
