package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EnchantingOffersTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @TempDir
  Path data;

  private TestAdapt adapt;

  @BeforeEach
  void start() {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of(SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void boostRaisesCostAndLevelWithinTheCaps() {
    EnchantOffer low = new EnchantOffer(SHARPNESS, 1, 5);
    EnchantOffer high = new EnchantOffer(SHARPNESS, 4, 28);
    List<EnchantOffer> offers = new ArrayList<>(Arrays.asList(low, null, high));

    assertThat(EnchantingOffers.boost(offers, 6)).isTrue();

    assertThat(low.cost()).isEqualTo(11);
    assertThat(low.level()).isEqualTo(3);
    assertThat(high.cost()).isEqualTo(30);
    assertThat(high.level()).isEqualTo(5);
  }

  @Test
  void boostWithNoOffersChangesNothing() {
    assertThat(EnchantingOffers.boost(null, 6)).isFalse();
    assertThat(EnchantingOffers.boost(List.of(), 6)).isFalse();
  }
}
