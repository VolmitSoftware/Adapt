package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.item.ItemRef;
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

/** Axes leading Brewing, second ability: Drawn Venom pulls harmful effects off the player into the axe. */
class DrawnVenomTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakePlayer player;
  private FakeLiving witch;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillBrewing.class));
    axes.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    axes.bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    player = axes.bench.player;
    player.holding(FakeItem.tool("iron_axe", 250));
    witch = MutationKit.zombie(axes.bench.world, 6.5D, 61D, 6.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aHarmfulEffectIsRemovedFromThePlayerAndCoatsTheAxe() {
    axes.bench.ability("axes", "brewing", AbilitySlot.SECOND, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    EntityPotionEffectEvent event = land(POISON, 300, 1, witch, EntityPotionEffectEvent.Cause.POTION_SPLASH);

    assertThat(event.isCancelled()).isTrue();
    EdgeCoat.Coat coat = EdgeCoat.read(player.inventory().mainHand());
    assertThat(coat.hits()).isEqualTo(8);
    assertThat(coat.effects()).hasSize(1);
    assertThat(coat.effects().get(0).type()).isEqualTo(POISON);
    assertThat(coat.effects().get(0).amplifier()).isEqualTo(1);
    assertThat(coat.effects().get(0).durationTicks()).isEqualTo(80);
  }

  @Test
  void effectsFromYourOwnPotionsAreNeverDrawn() {
    axes.bench.ability("axes", "brewing", AbilitySlot.SECOND, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    EntityPotionEffectEvent thrown = land(POISON, 300, 0, player, EntityPotionEffectEvent.Cause.POTION_SPLASH);
    EntityPotionEffectEvent drunk = land(POISON, 300, 0, player, EntityPotionEffectEvent.Cause.POTION_DRINK);

    assertThat(thrown.isCancelled()).isFalse();
    assertThat(drunk.isCancelled()).isFalse();
    assertThat(EdgeCoat.read(player.inventory().mainHand())).isNull();
  }

  @Test
  void aSecondDrawWaitsForTheCooldown() {
    axes.bench.ability("axes", "brewing", AbilitySlot.SECOND, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    EntityPotionEffectEvent first = land(POISON, 300, 0, witch, EntityPotionEffectEvent.Cause.ATTACK);
    EntityPotionEffectEvent second = land(SLOWNESS, 300, 0, witch, EntityPotionEffectEvent.Cause.ATTACK);

    assertThat(first.isCancelled()).isTrue();
    assertThat(second.isCancelled()).isFalse();
    assertThat(axes.bench.ready(axes.bench.handler("axes", "brewing", AbilitySlot.SECOND, DrawnVenom.class))).isFalse();
  }

  @Test
  void theDrawnEffectJoinsASteepedEdgeCoat() {
    axes.bench.ability("axes", "brewing", AbilitySlot.SECOND, 2);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    ItemRef axe = player.inventory().mainHand().copy();
    EdgeCoat.write(axe, new EdgeCoat.Coat(24, 0D, List.of(EffectInstance.of(POISON, 100, 0))), "x");
    player.inventory().setMainHand(axe);

    land(SLOWNESS, 300, 1, witch, EntityPotionEffectEvent.Cause.ATTACK);

    EdgeCoat.Coat coat = EdgeCoat.read(player.inventory().mainHand());
    assertThat(coat.effects()).extracting(EffectInstance::type).containsExactlyInAnyOrder(POISON, SLOWNESS);
    assertThat(coat.hits()).isEqualTo(24);
  }

  @Test
  void theCoatSpreadsOnTheNextSwingForTheDrawnSeconds() {
    axes.bench.ability("axes", "brewing", AbilitySlot.SECOND, 2);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    land(POISON, 300, 0, witch, EntityPotionEffectEvent.Cause.ATTACK);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_DRAWN_VENOM);

    axes.bench.kit.hit(player, zombie, 8D, false);

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(120);
    assertThat(EdgeCoat.read(player.inventory().mainHand()).hits()).isEqualTo(11);
    assertThat(cues).hasSize(1);
  }

  @Test
  void aPlayerHitByTheCoatTakesAtMostLevelTwoForFourSeconds() {
    axes.bench.ability("axes", "brewing", AbilitySlot.SECOND, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    land(SLOWNESS, 300, 3, witch, EntityPotionEffectEvent.Cause.ATTACK);
    FakePlayer victim = axes.bench.platform.player("Victim", 0.5D, 61D, 2.5D);

    axes.bench.kit.hit(player, victim, 8D, false);

    assertThat(victim.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(victim.effect(SLOWNESS).durationTicks()).isEqualTo(80);
  }

  @Test
  void aHigherLevelDrawsMoreSwingsForLonger() {
    axes.bench.ability("axes", "brewing", AbilitySlot.SECOND, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    land(POISON, 300, 0, witch, EntityPotionEffectEvent.Cause.ATTACK);

    EdgeCoat.Coat coat = EdgeCoat.read(player.inventory().mainHand());
    assertThat(coat.hits()).isEqualTo(16);
    assertThat(coat.effects().get(0).durationTicks()).isEqualTo(160);
  }

  @Test
  void nothingIsDrawnWithoutAnAxeInTheMainHand() {
    axes.bench.ability("axes", "brewing", AbilitySlot.SECOND, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    player.holding(FakeItem.tool("iron_sword", 250));

    EntityPotionEffectEvent event = land(POISON, 300, 0, witch, EntityPotionEffectEvent.Cause.ATTACK);

    assertThat(event.isCancelled()).isFalse();
  }

  @Test
  void aBeneficialEffectIsLeftAlone() {
    axes.bench.ability("axes", "brewing", AbilitySlot.SECOND, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    Id speed = Id.minecraft("speed");
    axes.bench.platform.host().effect(speed, EffectCategory.BENEFICIAL, false);

    EntityPotionEffectEvent event = land(speed, 300, 0, witch, EntityPotionEffectEvent.Cause.ATTACK);

    assertThat(event.isCancelled()).isFalse();
  }

  @Test
  void holdingBothAbilitiesPaysOneSwingAndAppliesTheBrewOnce() {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 1);
    axes.bench.kit.learn("axes", "brewing", AbilitySlot.SECOND, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    land(POISON, 300, 0, witch, EntityPotionEffectEvent.Cause.ATTACK);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);

    axes.bench.kit.hit(player, zombie, 8D, false);

    assertThat(EdgeCoat.read(player.inventory().mainHand()).hits()).isEqualTo(7);
    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(80);
  }

  private EntityPotionEffectEvent land(Id type, int ticks, int amplifier, EntityRef source, EntityPotionEffectEvent.Cause cause) {
    EntityPotionEffectEvent event = new EntityPotionEffectEvent(player, type, null, EffectInstance.of(type, ticks, amplifier),
        EntityPotionEffectEvent.Action.ADDED, cause);
    event.setSource(source);
    axes.bench.adapt.post(event);
    return event;
  }
}
