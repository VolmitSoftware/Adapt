package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Brewing, first ability: Steeped Edge coats an axe with a harmful potion and spreads it on every hit. */
class SteepedEdgeTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id WITHER = Id.minecraft("wither");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakePlayer player;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillBrewing.class));
    axes.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    axes.bench.platform.host().effect(WITHER, EffectCategory.HARMFUL, false);
    axes.bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    axes.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    axes.bench.platform.host().effect(INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
    player = axes.bench.player;
    player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void coatingSpendsThePotionAndDoesNotThrowIt() {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    player.inventory().setOffHand(potion("splash_potion", 2, EffectInstance.of(POISON, 400, 1)));

    PlayerInteractEvent main = click(Hand.MAIN_HAND, player.inventory().mainHand());
    PlayerInteractEvent off = click(Hand.OFF_HAND, player.inventory().offHand());

    assertThat(player.inventory().offHand().amount()).isEqualTo(1);
    assertThat(main.useItem()).isEqualTo(UseResult.DENY);
    assertThat(off.useItem()).isEqualTo(UseResult.DENY);
    EdgeCoat.Coat coat = EdgeCoat.read(player.inventory().mainHand());
    assertThat(coat.hits()).isEqualTo(16);
    assertThat(coat.effects()).hasSize(1);
    assertThat(coat.effects().get(0).durationTicks()).isEqualTo(100);
    assertThat(coat.effects().get(0).amplifier()).isEqualTo(1);
  }

  @Test
  void theCoatAppliesOnTheHitAndTheArcAndCostsOneSwing() {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    coatWith(potion("splash_potion", 1, EffectInstance.of(POISON, 400, 0)));
    FakeLiving first = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    FakeLiving beside = MutationKit.zombie(axes.bench.world, 1.5D, 61D, 2.5D);
    FakeLiving far = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 30D);

    axes.bench.kit.hit(player, first, 8D, false);

    assertThat(first.effect(POISON).durationTicks()).isEqualTo(100);
    assertThat(beside.hasEffect(POISON)).isTrue();
    assertThat(far.hasEffect(POISON)).isFalse();
    assertThat(EdgeCoat.read(player.inventory().mainHand()).hits()).isEqualTo(15);
  }

  @Test
  void aThrownAxeCarriesTheCoatAndSmashesWithIt() {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    axes.bench.upgrade("axes", Worldsplitter.class, 1);
    coatWith(potion("splash_potion", 1, EffectInstance.of(WITHER, 400, 0)));
    FakeLiving target = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);

    ProjectileRef ball = axes.worldsplitterThrow();
    assertThat(ball).isNotNull();
    axes.land(ball, target);

    assertThat(target.hasEffect(WITHER)).isTrue();
    assertThat(target.effect(WITHER).durationTicks()).isEqualTo(100);
  }

  @Test
  void aPlayerHitTakesAtMostLevelTwoForFourSeconds() {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    coatWith(potion("lingering_potion", 1, EffectInstance.of(SLOWNESS, 4_000, 3)));
    FakePlayer victim = axes.bench.platform.player("Victim", 0.5D, 61D, 2.5D);

    axes.bench.kit.hit(player, victim, 8D, false);

    assertThat(victim.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(victim.effect(SLOWNESS).durationTicks()).isEqualTo(80);
  }

  @Test
  void aMobTakesTheFullAmplifierUpToEightSeconds() {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    coatWith(potion("splash_potion", 1, EffectInstance.of(WITHER, 4_000, 2)));
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);

    axes.bench.kit.hit(player, zombie, 8D, false);

    assertThat(zombie.effect(WITHER).amplifier()).isEqualTo(2);
    assertThat(zombie.effect(WITHER).durationTicks()).isEqualTo(160);
  }

  @Test
  void aBeneficialPotionIsRefusedAndStillThrowable() {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    player.inventory().setOffHand(potion("splash_potion", 1, EffectInstance.of(SPEED, 400, 0)));

    PlayerInteractEvent off = click(Hand.OFF_HAND, player.inventory().offHand());

    assertThat(player.inventory().offHand().amount()).isEqualTo(1);
    assertThat(off.useItem()).isNotEqualTo(UseResult.DENY);
    assertThat(EdgeCoat.read(player.inventory().mainHand())).isNull();
  }

  @Test
  void aNewCoatReplacesTheOldOne() {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    coatWith(potion("splash_potion", 1, EffectInstance.of(POISON, 400, 0)));
    player.inventory().setOffHand(potion("splash_potion", 1, EffectInstance.of(WITHER, 400, 0)));

    click(Hand.MAIN_HAND, player.inventory().mainHand());

    EdgeCoat.Coat coat = EdgeCoat.read(player.inventory().mainHand());
    assertThat(coat.effects()).hasSize(1);
    assertThat(coat.effects().get(0).type()).isEqualTo(WITHER);
  }

  @Test
  void aHigherLevelCarriesMoreSwingsForLonger() {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    player.inventory().setOffHand(potion("splash_potion", 1, EffectInstance.of(POISON, 400, 0)));

    click(Hand.MAIN_HAND, player.inventory().mainHand());

    EdgeCoat.Coat coat = EdgeCoat.read(player.inventory().mainHand());
    assertThat(coat.hits()).isEqualTo(32);
    assertThat(coat.effects().get(0).durationTicks()).isEqualTo(160);
  }

  @Test
  void anInstantDamagePotionDealsMagicDamagePerHit() {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 2);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    coatWith(potion("splash_potion", 1, EffectInstance.of(INSTANT_DAMAGE, 1, 0)));
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);

    axes.bench.kit.hit(player, zombie, 8D, false);

    assertThat(zombie.damageTaken()).isEqualTo(3D);
  }

  @Test
  void aPlayerWithoutTheAbilityCarriesNoCoatEffect() {
    axes.bench.kit.mutate("axes", "brewing");
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    ItemRef axe = player.inventory().mainHand().copy();
    EdgeCoat.write(axe, new EdgeCoat.Coat(10, 0D, List.of(EffectInstance.of(POISON, 100, 0))), "x");
    player.inventory().setMainHand(axe);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);

    axes.bench.kit.hit(player, zombie, 8D, false);

    assertThat(zombie.hasEffect(POISON)).isFalse();
    assertThat(EdgeCoat.read(player.inventory().mainHand()).hits()).isEqualTo(10);
  }

  @Test
  void theCoatAndEachHitSendTheirCue() {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_STEEPED_EDGE);
    player.inventory().setOffHand(potion("splash_potion", 1, EffectInstance.of(POISON, 400, 0)));

    click(Hand.MAIN_HAND, player.inventory().mainHand());
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    axes.bench.kit.hit(player, zombie, 8D, false);

    assertThat(cues).hasSize(2);
  }

  private void coatWith(ItemRef potion) {
    player.inventory().setOffHand(potion);
    click(Hand.MAIN_HAND, player.inventory().mainHand());
  }

  private PlayerInteractEvent click(Hand hand, ItemRef item) {
    PlayerInteractEvent event = new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, hand, item, null, null, null,
        UseResult.DENY, UseResult.DEFAULT);
    axes.bench.adapt.post(event);
    return event;
  }

  private static ItemRef potion(String type, int amount, EffectInstance effect) {
    FakeItem potion = new FakeItem(Id.minecraft(type), amount);
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(effect)));
    return potion;
  }
}
