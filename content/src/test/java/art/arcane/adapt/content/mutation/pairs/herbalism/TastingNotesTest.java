package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerRespawnEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Discovery, third ability: Tasting Notes turns every new food into permanent maximum hearts. */
class TastingNotesTest {
  private static final Id HEARTS = Id.adapt("herbalism-tasting-notes-hearts");
  private static final List<String> FOODS = List.of("bread", "apple", "carrot", "potato", "beetroot", "cookie",
      "melon_slice", "sweet_berries", "baked_potato", "pumpkin_pie", "cooked_beef", "cooked_porkchop", "cod",
      "salmon", "dried_kelp", "mutton", "rabbit", "beef", "porkchop", "chicken", "cooked_chicken", "cooked_cod",
      "cooked_salmon", "cooked_mutton", "cooked_rabbit", "rabbit_stew", "beetroot_soup", "mushroom_stew",
      "rotten_flesh", "spider_eye", "poisonous_potato", "tropical_fish", "golden_apple");

  @TempDir
  Path data;

  private SignatureBench bench;
  private TastingNotes notes;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillDiscovery.class));
    for (String food : FOODS) {
      bench.platform.items().edible(food);
    }
    bench.platform.items().edible("pufferfish").edible("chorus_fruit").edible("honey_bottle")
        .edible("enchanted_golden_apple");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNewFoodTypeIsRecordedOnceAndEatingItAgainDoesNothing() {
    learn(1);

    eat("bread");
    eat("bread");

    assertThat(notes.notes(tasted())).isEqualTo(1);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void everySixthNoteAddsAHeart() {
    learn(1);
    eatFirst(5);
    assertThat(hearts()).isZero();

    eatFirst(6);

    assertThat(hearts()).isEqualTo(1);
    assertThat(bench.player.modifier(Attributes.MAX_HEALTH, HEARTS).amount()).isEqualTo(2D);
  }

  @Test
  void onlyTheNoteThatAddsAHeartPlaysTheHeartCue() {
    learn(1);
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      eatFirst(5);
      assertThat(cues.sent(TastingNotes.HEART_CUE)).isFalse();

      eat(FOODS.get(5));
      eat(FOODS.get(6));

      assertThat(cues.named(TastingNotes.HEART_CUE)).singleElement()
          .satisfies((HerbalismCueSpy.Sent heart) -> assertThat(heart.args().integer("hearts", 0)).isEqualTo(1));
    }
  }

  @Test
  void rareFoodsCountDouble() {
    learn(1);
    eat("pufferfish");
    eat("chorus_fruit");
    eat("honey_bottle");
    assertThat(notes.notes(tasted())).isEqualTo(6);

    assertThat(hearts()).isEqualTo(1);
  }

  @Test
  void theHeartCapFollowsTheLevel() {
    int[] caps = {2, 3, 4};
    for (int level = 1; level <= 3; level++) {
      bench.close();
      start();
      learn(level);
      notes.getConfig().foodsPerHeart = 1;
      eatFirst(10);
      assertThat(hearts()).isEqualTo(caps[level - 1]);
    }
  }

  @Test
  void theModifierIsRestoredOnRespawn() {
    learn(1);
    eat("pufferfish");
    eat("chorus_fruit");
    eat("honey_bottle");
    bench.player.removeModifier(Attributes.MAX_HEALTH, HEARTS);
    assertThat(hearts()).isZero();

    bench.adapt.post(new PlayerRespawnEvent(bench.player, bench.player.location(), false, false));
    bench.advance(2);

    assertThat(hearts()).isEqualTo(1);
  }

  private int hearts() {
    AttributeMod mod = bench.player.modifier(Attributes.MAX_HEALTH, HEARTS);
    return mod == null ? 0 : (int) (mod.amount() / 2D);
  }

  private java.util.Set<String> tasted() {
    return notes.foods(bench.player);
  }

  private void learn(int level) {
    bench.ability("herbalism", "discovery", AbilitySlot.THIRD, level);
    notes = bench.handler("herbalism", "discovery", AbilitySlot.THIRD, TastingNotes.class);
    assertThat(notes).isNotNull();
  }

  private void eatFirst(int count) {
    for (int i = 0; i < count; i++) {
      eat(FOODS.get(i));
    }
  }

  private void eat(String food) {
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, new FakeItem(Id.minecraft(food), 1), Hand.MAIN_HAND, null));
  }
}
