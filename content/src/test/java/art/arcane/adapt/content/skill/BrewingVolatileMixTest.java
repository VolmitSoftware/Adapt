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
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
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
import static org.assertj.core.api.Assertions.within;

class BrewingVolatileMixTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillBrewing brewing;
  private FakeLiving zombie;
  private FakeLiving bystander;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    platform.host().effect(Brews.INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
    player = platform.player("Brewer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillBrewing.class));
    profile = adapt.join(player);
    brewing = (SkillBrewing) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("brewing");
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

  @Test
  void aSetOffMixActsOneLevelAboveEachBrewForTheMixTime() {
    masterwork();
    brewing.getConfig().masterworkMixMillis = 2000L;

    splash(EffectInstance.of(POISON, 900, 1));
    splash(EffectInstance.of(SLOWNESS, 1800, 0));
    platform.scheduler().advance(2);

    assertThat(bystander.effect(POISON).amplifier()).isEqualTo(2);
    assertThat(bystander.effect(POISON).durationTicks()).isEqualTo(40);
    assertThat(bystander.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(bystander.effect(SLOWNESS).durationTicks()).isEqualTo(40);
    assertThat(zombie.effect(POISON).amplifier()).isEqualTo(2);
    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(40);
  }

  @Test
  void aSetOffMixSkipsCreaturesBeyondItsRadiusAndTheBrewer() {
    masterwork();
    FakeLiving far = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 9.5D, 61D, 5.5D)));

    splash(EffectInstance.of(POISON, 900, 0));
    splash(EffectInstance.of(SLOWNESS, 1800, 0));
    platform.scheduler().advance(2);

    assertThat(bystander.effect(POISON)).isNotNull();
    assertThat(far.effect(POISON)).isNull();
    assertThat(far.effect(SLOWNESS)).isNull();
    assertThat(player.effect(POISON)).isNull();
    assertThat(player.effect(SLOWNESS)).isNull();
  }

  @Test
  void aLingeringCloudOfYourBrewSetsOffTheSplashAlreadyThere() {
    masterwork();
    splash(EffectInstance.of(POISON, 900, 0));

    ItemRef lingering = Potions.of(Potions.Type.LINGERING).addEffect(EffectInstance.of(SLOWNESS, 1800, 0)).build();
    Brews.stamp(lingering, player.uuid());
    cloud(lingering, EffectInstance.of(SLOWNESS, 450, 0));
    platform.scheduler().advance(2);

    assertThat(bystander.effect(POISON).amplifier()).isEqualTo(1);
    assertThat(bystander.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(zombie.effect(POISON).amplifier()).isEqualTo(1);
  }

  @Test
  void aLingeringCloudSomeoneElseBrewedSetsNothingOff() {
    masterwork();
    splash(EffectInstance.of(POISON, 900, 0));

    ItemRef foreign = Potions.of(Potions.Type.LINGERING).addEffect(EffectInstance.of(SLOWNESS, 1800, 0)).build();
    cloud(foreign, EffectInstance.of(SLOWNESS, 450, 0));
    platform.scheduler().advance(2);

    assertThat(bystander.effect(POISON)).isNull();
    assertThat(bystander.effect(SLOWNESS)).isNull();
  }

  @Test
  void aCreatureUnderAnotherBrewersBrewIsNotSetOff() {
    masterwork();
    FakePlayer rival = platform.player("Rival", 0.5D, 61D, -6.5D);
    masterwork(adapt.join(rival));
    ItemRef rivalPoison = Potions.of(Potions.Type.SPLASH).addEffect(EffectInstance.of(POISON, 900, 0)).build();
    Brews.stamp(rivalPoison, rival.uuid());
    post(rivalPoison, rival);

    splash(EffectInstance.of(SLOWNESS, 1800, 0));
    platform.scheduler().advance(2);

    assertThat(bystander.effect(POISON)).isNull();
    assertThat(bystander.effect(SLOWNESS)).isNull();
  }

  @Test
  void aBrewThatHasWornOffSetsNothingOff() throws InterruptedException {
    masterwork();
    brewing.getConfig().masterworkMixWindowMillis = 0L;

    splash(EffectInstance.of(POISON, 1, 0));
    // A one-tick brew marks the creature for 50 ms of wall time.
    Thread.sleep(80L);
    splash(EffectInstance.of(SLOWNESS, 1800, 0));
    platform.scheduler().advance(2);

    assertThat(bystander.effect(POISON)).isNull();
    assertThat(bystander.effect(SLOWNESS)).isNull();
  }

  @Test
  void anInstantBrewSetsOffWithinTheMixWindowAndHitsOneLevelHarder() {
    masterwork();

    splash(EffectInstance.of(Brews.INSTANT_DAMAGE, 1, 0));
    splash(EffectInstance.of(POISON, 900, 0));
    platform.scheduler().advance(2);

    assertThat(bystander.health()).isCloseTo(8D, within(1.0E-9D));
    assertThat(bystander.effect(POISON).amplifier()).isEqualTo(1);
  }

  private void splash(EffectInstance effect) {
    ItemRef potion = Potions.of(Potions.Type.SPLASH).addEffect(effect).build();
    Brews.stamp(potion, player.uuid());
    post(potion);
  }

  private void post(ItemRef potion) {
    post(potion, player);
  }

  private void post(ItemRef potion, FakePlayer thrower) {
    FakeProjectile thrown = new FakeProjectile(potion.type(), zombie.location());
    thrown.setShooter(thrower);
    thrown.setItem(potion);
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    affected.put(zombie, 1D);
    adapt.post(new PotionSplashEvent(thrown, potion, Brews.effects(potion), affected));
  }

  /** Breaks {@code potion} into a cloud, which copies its stamp, and lets the cloud reach the zombie with {@code effect}. */
  private void cloud(ItemRef potion, EffectInstance effect) {
    FakeProjectile thrown = new FakeProjectile(potion.type(), zombie.location());
    thrown.setShooter(player);
    thrown.setItem(potion);
    FakeEntity cloud = platform.world().add(new FakeEntity(Id.minecraft("area_effect_cloud"), zombie.location()));
    adapt.post(new LingeringPotionSplashEvent(thrown, potion, cloud));
    adapt.post(new AreaEffectCloudApplyEvent(cloud, player, null, List.of(effect), List.of(zombie)));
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
    masterwork(profile);
  }

  private void masterwork(AdaptPlayer brewer) {
    PlayerSkillLine line = brewer.getData().getSkillLine("brewing");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(brewer.getData(), brewing)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
