package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Brewing, second ability: Brewed Insight charges the book from drunk potions. */
class BrewedInsightTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @Test
  void fourThreeMinutePotionsRaiseTheBookAtTheFirstLevel() {
    bench.ability("enchanting", "brewing", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "brewing", AbilitySlot.SECOND, BrewedInsight.class)).isNotNull();
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

    drink(3);
    assertThat(level()).isEqualTo(1);
    drink(1);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void theTopLevelNeedsTwo() {
    bench.ability("enchanting", "brewing", AbilitySlot.SECOND, 3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

    drink(2);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void drinkingWithoutABookChargesNothing() {
    bench.ability("enchanting", "brewing", AbilitySlot.SECOND, 3);
    bench.player.inventory().setOffHand(FakeItem.of("torch"));

    drink(5);

    assertThat(bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("torch"));
  }

  private void drink(int times) {
    for (int i = 0; i < times; i++) {
      FakeItem potion = FakeItem.of("potion");
      potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(Id.minecraft("speed"), 3600, 0))));
      bench.adapt.post(new PlayerItemConsumeEvent(bench.player, potion, Hand.MAIN_HAND, FakeItem.of("glass_bottle")));
    }
  }

  private int level() {
    return bench.player.inventory().offHand().storedEnchantments().get(SHARPNESS);
  }
}
