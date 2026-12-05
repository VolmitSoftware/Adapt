package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BrewingVolatileMixTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private FakeLiving zombie;
  private FakeLiving bystander;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    player = platform.player("Brewer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillBrewing.class));
    profile = adapt.join(player);
    zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 4.5D, 61D, 0.5D)));
    bystander = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 8.5D, 61D, 0.5D)));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aSecondDifferentBrewSetsBothOffOnCreaturesNearby() {
    masterwork();

    splash(EffectInstance.of(POISON, 900, 0));
    splash(EffectInstance.of(SLOWNESS, 1800, 0));
    platform.scheduler().advance(2);

    assertThat(bystander.effect(POISON)).isNotNull();
    assertThat(bystander.effect(POISON).amplifier()).isEqualTo(1);
    assertThat(bystander.effect(POISON).durationTicks()).isLessThanOrEqualTo(100);
    assertThat(bystander.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void theSameBrewTwiceSetsNothingOff() {
    masterwork();

    splash(EffectInstance.of(POISON, 900, 0));
    splash(EffectInstance.of(POISON, 900, 0));
    platform.scheduler().advance(2);

    assertThat(bystander.effect(POISON)).isNull();
  }

  @Test
  void twoBrewsSetNothingOffWithoutMasterwork() {
    splash(EffectInstance.of(POISON, 900, 0));
    splash(EffectInstance.of(SLOWNESS, 1800, 0));
    platform.scheduler().advance(2);

    assertThat(bystander.effect(POISON)).isNull();
    assertThat(bystander.effect(SLOWNESS)).isNull();
  }

  @Test
  void aBrewSomeoneElseMadeSetsNothingOff() {
    masterwork();
    splash(EffectInstance.of(POISON, 900, 0));

    ItemRef foreign = Potions.of(Potions.Type.SPLASH).addEffect(EffectInstance.of(SLOWNESS, 1800, 0)).build();
    post(foreign);
    platform.scheduler().advance(2);

    assertThat(bystander.effect(POISON)).isNull();
  }

  private void splash(EffectInstance effect) {
    ItemRef potion = Potions.of(Potions.Type.SPLASH).addEffect(effect).build();
    Brews.stamp(potion, player.uuid());
    post(potion);
  }

  private void post(ItemRef potion) {
    FakeProjectile thrown = new FakeProjectile(potion.type(), zombie.location());
    thrown.setShooter(player);
    thrown.setItem(potion);
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    affected.put(zombie, 1D);
    adapt.post(new PotionSplashEvent(thrown, potion, Brews.effects(potion), affected));
  }

  @Test
  void anUnmasterworkForgetsTheBrewWaitingToBeSetOff() {
    masterwork();
    splash(EffectInstance.of(POISON, 900, 0));

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("brewing"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    masterwork();
    splash(EffectInstance.of(SLOWNESS, 1800, 0));
    platform.scheduler().advance(2);

    assertThat(bystander.effect(POISON)).isNull();
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("brewing");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(),
        AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("brewing"))).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
