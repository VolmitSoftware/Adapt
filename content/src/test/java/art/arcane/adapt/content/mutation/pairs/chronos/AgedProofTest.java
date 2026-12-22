package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.BrewerBoundPotions;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Brewing, first ability: Aged Proof ages an off-hand potion one strength past a stand. */
class AgedProofTest {
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id NIGHT_VISION = Id.minecraft("night_vision");
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void amplifierRisesByOne() {
    learn(1);
    potion("potion", STRENGTH, 1800, 1);

    AuraBench.use(bench, null);

    EffectInstance aged = only();
    assertThat(aged.type()).isEqualTo(STRENGTH);
    assertThat(aged.amplifier()).isEqualTo(2);
    assertThat(aged.durationTicks()).isEqualTo(1800);
    assertThat(AuraBench.stored(bench)).isEqualTo(520D);
    assertThat(BrewerBoundPotions.boundTo(offHand())).isEqualTo(bench.player.uuid());
  }

  @Test
  void theTopLevelLengthensTheEffectAndCostsLess() {
    learn(3);
    potion("splash_potion", SLOWNESS, 1800, 0);

    AuraBench.use(bench, null);

    assertThat(only().amplifier()).isEqualTo(1);
    assertThat(only().durationTicks()).isEqualTo(2700);
    assertThat(AuraBench.stored(bench)).isEqualTo(760D);
  }

  @Test
  void effectsWithNoStrongerLevelGainHalfTheirDuration() {
    learn(1);
    potion("potion", NIGHT_VISION, 3600, 0);

    AuraBench.use(bench, null);

    assertThat(only().amplifier()).isZero();
    assertThat(only().durationTicks()).isEqualTo(5400);
  }

  @Test
  void healingAndHarmingAreRefused() {
    learn(3);
    potion("splash_potion", Id.minecraft("instant_damage"), 1, 1);

    AuraBench.use(bench, null);

    assertThat(AgedProof.aged(offHand())).isFalse();
    assertThat(AuraBench.stored(bench)).isEqualTo(1000D);

    FakeItem healing = FakeItem.of("potion");
    healing.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(Id.minecraft("instant_health"), 1, 0))));
    bench.player.inventory().setOffHand(healing);
    AuraBench.use(bench, null);

    assertThat(AgedProof.aged(offHand())).isFalse();
    assertThat(AuraBench.stored(bench)).isEqualTo(1000D);
  }

  @Test
  void turtleMasterIsRefused() {
    learn(3);
    FakeItem turtle = FakeItem.of("potion");
    turtle.setPotionContents(PotionContents.of(Id.minecraft("turtle_master")));
    bench.player.inventory().setOffHand(turtle);

    AuraBench.use(bench, null);

    assertThat(AgedProof.aged(offHand())).isFalse();
    assertThat(AuraBench.stored(bench)).isEqualTo(1000D);
  }

  @Test
  void amplifiedStrengthCapsAtThreeMinutes() {
    learn(3);
    potion("potion", STRENGTH, 9600, 0);

    AuraBench.use(bench, null);

    assertThat(only().amplifier()).isEqualTo(1);
    assertThat(only().durationTicks()).isEqualTo(3600);
  }

  @Test
  void eachPotionAgesOnce() {
    learn(1);
    potion("potion", STRENGTH, 1800, 1);
    AuraBench.use(bench, null);
    bench.advance(5);

    AuraBench.use(bench, null);

    assertThat(only().amplifier()).isEqualTo(2);
    assertThat(AuraBench.stored(bench)).isEqualTo(520D);
  }

  @Test
  void aBottleShortOfTheCostAgesNothing() {
    learn(1);
    AuraBench.bottle(bench, 300D);
    potion("potion", STRENGTH, 1800, 1);

    AuraBench.use(bench, null);

    assertThat(AgedProof.aged(offHand())).isFalse();
    assertThat(AuraBench.stored(bench)).isEqualTo(300D);
  }

  @Test
  void timeLordAddsAtMostHalfToAnAgedEffect() {
    learn(1);
    potion("potion", STRENGTH, 1800, 1);
    AuraBench.use(bench, null);
    ItemRef aged = offHand();

    drink(aged, EffectInstance.of(STRENGTH, 1000, 2));

    assertThat(bench.player.effect(STRENGTH).durationTicks()).isEqualTo(1500);
  }

  @Test
  void timeLordStretchesAPlainPotionFully() {
    learn(1);
    FakeItem plain = potionItem("potion", STRENGTH, 1000, 1);

    drink(plain, EffectInstance.of(STRENGTH, 1000, 1));

    assertThat(bench.player.effect(STRENGTH).durationTicks()).isEqualTo(1750);
  }

  @Test
  void stampedPotionsAreRefusedByStands() {
    learn(1);
    potion("potion", STRENGTH, 1800, 1);
    AuraBench.use(bench, null);
    bench.world.set(3, SignatureBench.Y, 0, "brewing_stand");

    BrewEvent brew = bench.adapt.post(new BrewEvent(bench.world.blockAt(3, SignatureBench.Y, 0), FakeItem.of("gunpowder"),
        List.of(offHand()), List.of(FakeItem.of("splash_potion")), 10, 0));

    assertThat(brew.isCancelled()).isTrue();
  }

  @Test
  void stampedLingeringCannotBeCraftedIntoArrows() {
    learn(1);
    potion("lingering_potion", POISON, 900, 1);
    AuraBench.use(bench, null);
    List<ItemRef> matrix = new ArrayList<>();
    for (int i = 0; i < 8; i++) {
      matrix.add(FakeItem.of("arrow"));
    }
    matrix.add(offHand());

    PrepareItemCraftEvent craft = bench.adapt.post(new PrepareItemCraftEvent(bench.player, matrix, Id.minecraft("tipped_arrow"),
        CraftItemEvent.RecipeKind.OTHER, false, new FakeItem(Id.minecraft("tipped_arrow"), 8)));

    assertThat(craft.result() == null || craft.result().isEmpty()).isTrue();
  }

  @Test
  void theOffHandPotionSwirlsWithTheAgedProofCue() {
    learn(1);
    potion("potion", STRENGTH, 1800, 1);
    List<AdaptEffectEvent> cues = new ArrayList<>();
    bench.adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && AgedProof.CUE.equals(event.cue())) {
        cues.add(event);
      }
    });

    AuraBench.use(bench, null);

    assertThat(cues).hasSize(1);
  }

  private void learn(int level) {
    bench.ability("chronos", "brewing", AbilitySlot.FIRST, level);
    WatchBench.learnTimeLord(bench);
    AuraBench.bottle(bench, 1000D);
  }

  private void drink(ItemRef potion, EffectInstance effect) {
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, potion, Hand.MAIN_HAND, FakeItem.of("glass_bottle")));
    bench.player.addEffect(effect);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, effect.type(), null, effect,
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.POTION_DRINK));
    bench.advance(2);
  }

  private void potion(String type, Id effect, int ticks, int amplifier) {
    bench.player.inventory().setOffHand(potionItem(type, effect, ticks, amplifier));
  }

  private static FakeItem potionItem(String type, Id effect, int ticks, int amplifier) {
    FakeItem potion = FakeItem.of(type);
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(effect, ticks, amplifier))));
    return potion;
  }

  private ItemRef offHand() {
    return bench.player.inventory().offHand();
  }

  private EffectInstance only() {
    List<EffectInstance> effects = Brews.effects(offHand());
    assertThat(effects).hasSize(1);
    return effects.get(0);
  }
}
