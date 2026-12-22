package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BrewingMasteriesTest {
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Id POISON = Id.minecraft("poison");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id HASTE = Id.minecraft("haste");
  private static final Id SATURATION = Id.minecraft("saturation");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> brewing;
  private FakeLiving zombie;
  private FakeLiving bystander;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.host().effect(BLINDNESS, EffectCategory.HARMFUL, false);
    platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    platform.host().effect(RESISTANCE, EffectCategory.BENEFICIAL, false);
    platform.host().effect(HASTE, EffectCategory.BENEFICIAL, false);
    platform.host().effect(SATURATION, EffectCategory.BENEFICIAL, true);
    world = platform.world();
    player = platform.player("Brewer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillBrewing.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    brewing = registry.getSkill("brewing");
    PlayerSkillLine line = profile.getData().getSkillLine("brewing");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), brewing)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
    zombie = creature(4.5D);
    bystander = creature(6.5D);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void brewingDeclaresTwoMasteriesOverElevenAdaptationsAndACapstone() {
    assertThat(brewing.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(PoisonersRack.ID, TonicRack.ID);
    assertThat(brewing.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(brewing, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> brewing.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(brewing.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum()).isEqualTo(11);
    assertThat(Masteries.perk(brewing, Masteries.group(brewing, PoisonersRack.ID))).contains("3-block", "4s");
    assertThat(Masteries.capstoneText(brewing)).contains("same brew", "6 blocks");
  }

  @Test
  void poisonersRackLeavesACloudThatDosesACreatureWalkingInLater() {
    buy(PoisonersRack.ID);

    splash(EffectInstance.of(BLINDNESS, 600, 0));
    platform.scheduler().advance(30);
    FakeLiving late = creature(5.5D);
    platform.scheduler().advance(15);

    assertThat(bystander.effect(BLINDNESS)).isNotNull();
    assertThat(late.effect(BLINDNESS)).isNotNull();
  }

  @Test
  void poisonersRackDrawsOneLowCloudInTheBrewColourInsteadOfARingPerPulse() {
    buy(PoisonersRack.ID);
    List<AdaptEffectEvent> cues = new ArrayList<>();
    adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && BrewingDeclarations.Cues.POISONERS_CLOUD.equals(event.cue())) {
        cues.add(event);
      }
    });

    splash(EffectInstance.of(BLINDNESS, 600, 0));
    platform.scheduler().advance(45);

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().color("color", null)).isNotNull();
    assertThat(cues.getFirst().args().number("radius", 0D)).isPositive();
    assertThat(cues.getFirst().args().integer("ticks", 0)).isPositive();
  }

  @Test
  void thePoisonersRackCloudIsGoneAfterItsTime() {
    buy(PoisonersRack.ID);

    splash(EffectInstance.of(BLINDNESS, 600, 0));
    platform.scheduler().advance(100);
    FakeLiving late = creature(5.5D);
    platform.scheduler().advance(30);

    assertThat(late.effect(BLINDNESS)).isNull();
  }

  @Test
  void aHarmfulBrewSplashLeavesNoCloudWithoutPoisonersRack() {
    splash(EffectInstance.of(BLINDNESS, 600, 0));
    platform.scheduler().advance(30);

    assertThat(bystander.effect(BLINDNESS)).isNull();
  }

  @Test
  void poisonersRackLeavesNoCloudForABrewOutsideTheSix() {
    buy(PoisonersRack.ID);

    splash(EffectInstance.of(POISON, 600, 0));
    platform.scheduler().advance(30);

    assertThat(bystander.effect(POISON)).isNull();
  }

  @Test
  void tonicRackLeavesAnotherRunningTonicAtItsOwnTime() {
    buy(TonicRack.ID);
    player.addEffect(EffectInstance.of(RESISTANCE, 100, 0));

    drink(EffectInstance.of(HASTE, 3600, 0));
    platform.scheduler().advance(2);

    assertThat(player.effect(RESISTANCE).durationTicks()).isEqualTo(100);
  }

  @Test
  void tonicRackLengthensTheTonicDrunkByAQuarter() {
    buy(TonicRack.ID);

    drinkAndApply(EffectInstance.of(HASTE, 1200, 0));

    assertThat(player.effect(HASTE).durationTicks()).isEqualTo(1500);
  }

  @Test
  void aTonicKeepsItsBrewedTimeWithoutTonicRack() {
    drinkAndApply(EffectInstance.of(HASTE, 1200, 0));

    assertThat(player.effect(HASTE).durationTicks()).isEqualTo(1200);
  }

  @Test
  void tonicRackNeverLengthensSaturation() {
    buy(TonicRack.ID);

    drinkAndApply(EffectInstance.of(SATURATION, 20, 0));

    assertThat(player.effect(SATURATION).durationTicks()).isEqualTo(20);
  }

  @Test
  void aRunningTonicKeepsItsTimeWithoutTonicRack() {
    drink(EffectInstance.of(RESISTANCE, 1200, 0));
    player.addEffect(EffectInstance.of(RESISTANCE, 200, 0));

    drink(EffectInstance.of(HASTE, 1200, 0));

    assertThat(player.effect(RESISTANCE).durationTicks()).isEqualTo(200);
  }

  @Test
  void tonicRackLeavesAnEffectNoTonicGaveAlone() {
    buy(TonicRack.ID);
    player.addEffect(EffectInstance.of(RESISTANCE, 200, 0));

    drink(EffectInstance.of(HASTE, 1200, 0));

    assertThat(player.effect(RESISTANCE).durationTicks()).isEqualTo(200);
  }

  @Test
  void tonicRackNeverShortensALongerRunningTonic() {
    buy(TonicRack.ID);
    drink(EffectInstance.of(RESISTANCE, 2400, 0));
    player.addEffect(EffectInstance.of(RESISTANCE, 2400, 0));

    drink(EffectInstance.of(HASTE, 600, 1));

    assertThat(player.effect(RESISTANCE).durationTicks()).isEqualTo(2400);
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndSetsOffTheSameBrewTwice() {
    assertThat(Masteries.buyCapstone(profile.getData(), brewing)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    capstone();

    splash(stamped(EffectInstance.of(POISON, 900, 0)));
    splash(stamped(EffectInstance.of(POISON, 900, 0)));
    platform.scheduler().advance(2);

    assertThat(bystander.effect(POISON)).isNotNull();
    assertThat(bystander.effect(POISON).amplifier()).isEqualTo(1);
    assertThat(zombie.effect(POISON).amplifier()).isEqualTo(1);
  }

  @Test
  void theSameBrewTwiceSetsNothingOffWithEveryMasteryButNoCapstone() {
    buy(PoisonersRack.ID);
    buy(TonicRack.ID);

    splash(stamped(EffectInstance.of(POISON, 900, 0)));
    splash(stamped(EffectInstance.of(POISON, 900, 0)));
    platform.scheduler().advance(2);

    assertThat(bystander.effect(POISON)).isNull();
  }

  @Test
  void oneLingeringCloudNeverSetsItselfOffWithTheCapstone() {
    capstone();
    ItemRef potion = Potions.of(Potions.Type.LINGERING).addEffect(EffectInstance.of(POISON, 900, 0)).build();
    Brews.stamp(potion, player.uuid());
    FakeProjectile thrown = thrown(potion);
    FakeEntity cloud = world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), zombie.location()));
    adapt.post(new LingeringPotionSplashEvent(thrown, potion, cloud));

    for (int round = 0; round < 3; round++) {
      adapt.post(new AreaEffectCloudApplyEvent(cloud, player, null, List.of(EffectInstance.of(POISON, 225, 0)),
          List.of(zombie)));
    }
    platform.scheduler().advance(2);

    assertThat(bystander.effect(POISON)).isNull();
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), brewing, Masteries.group(brewing, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(PoisonersRack.ID);
    buy(TonicRack.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), brewing)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private FakeLiving creature(double x) {
    return world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 61D, 0.5D)));
  }

  private ItemRef stamped(EffectInstance effect) {
    ItemRef potion = Potions.of(Potions.Type.SPLASH).addEffect(effect).build();
    Brews.stamp(potion, player.uuid());
    return potion;
  }

  private void splash(EffectInstance effect) {
    splash(Potions.of(Potions.Type.SPLASH).addEffect(effect).build());
  }

  private void splash(ItemRef potion) {
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    affected.put(zombie, 1D);
    adapt.post(new PotionSplashEvent(thrown(potion), potion, Brews.effects(potion), affected));
  }

  private FakeProjectile thrown(ItemRef potion) {
    FakeProjectile thrown = world.add(new FakeProjectile(potion.type(), zombie.location()));
    thrown.setShooter(player);
    thrown.setItem(potion);
    return thrown;
  }

  private void drinkAndApply(EffectInstance effect) {
    drink(effect);
    player.addEffect(effect);
    platform.scheduler().advance(2);
  }

  private void drink(EffectInstance effect) {
    ItemRef potion = Potions.of(Potions.Type.REGULAR).addEffect(effect).build();
    adapt.post(new PlayerItemConsumeEvent(player, potion, Hand.MAIN_HAND, null));
  }
}
