package art.arcane.adapt.content.adaptation.brewing.upgraded;

import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AlchemistsBandolierNoticeTest {
  private static final Id SWIFTNESS = Id.minecraft("swiftness");
  private static final String SWIFTNESS_KEY = "item.minecraft.potion.effect.swiftness";

  @TempDir
  Path data;

  @Test
  void vanillaPotionRetainsItsTranslationBeforeAndAfterOpening() {
    TestPlatform platform = TestPlatform.builder(data).build();
    EffectInstance speed = EffectInstance.of(Id.minecraft("speed"), 3600, 0);
    platform.host().potion(SWIFTNESS, speed);
    try (TestAdapt adapt = TestAdapt.start(platform, List.of(SkillBrewing.class))) {
      var player = platform.player("Alchemist", 0.5D, 61D, 0.5D);
      adapt.join(player);
      var potion = new FakeItem(Id.minecraft("potion"), 1);
      potion.setPotionContents(PotionContents.of(SWIFTNESS));

      assertThat(potionLabel(potion)).isEqualTo(new Text.Argument("potion", "<lang:" + SWIFTNESS_KEY + ">", true));

      BrewingDoses.take(player, new BrewingDoses.Dose(potion, List.of(speed), player.inventory()::setOffHand));
      assertThat(BrewingDoses.opened(player.inventory().offHand())).isTrue();
      assertThat(potionLabel((FakeItem) player.inventory().offHand()))
          .isEqualTo(new Text.Argument("potion", "<lang:" + SWIFTNESS_KEY + ">", true));
    }
  }

  @Test
  void customNameThatLooksLikeATranslationKeyIsAnUntrustedLiteral() {
    TestPlatform platform = TestPlatform.builder(data).build();
    try (TestAdapt ignored = TestAdapt.start(platform, List.of(SkillBrewing.class))) {
      var potion = new FakeItem(Id.minecraft("potion"), 1);
      potion.setPotionContents(PotionContents.of(SWIFTNESS).withName(SWIFTNESS_KEY));

      assertThat(potionLabel(potion)).isEqualTo(new Text.Argument("potion", new Text.ComponentLiteral(SWIFTNESS_KEY), false));
    }
  }

  @Test
  void openedPotionUsesItsOriginalCustomNameAsAnUntrustedComponent() {
    TestPlatform platform = TestPlatform.builder(data).build();
    EffectInstance speed = EffectInstance.of(Id.minecraft("speed"), 3600, 0);
    platform.host().potion(SWIFTNESS, speed);
    try (TestAdapt adapt = TestAdapt.start(platform, List.of(SkillBrewing.class))) {
      var player = platform.player("Alchemist", 0.5D, 61D, 0.5D);
      adapt.join(player);
      var potion = new FakeItem(Id.minecraft("potion"), 1);
      String name = "QA [brew] \\<potion> &a";
      potion.setPotionContents(PotionContents.of(SWIFTNESS).withName(name));
      BrewingDoses.take(player, new BrewingDoses.Dose(potion, List.of(speed), player.inventory()::setOffHand));
      assertThat(BrewingDoses.opened(player.inventory().offHand())).isTrue();
      assertThat(potionLabel((FakeItem) player.inventory().offHand()))
          .isEqualTo(new Text.Argument("potion", new Text.ComponentLiteral(name), false));
    }
  }

  private static Text.Argument potionLabel(FakeItem potion) {
    return AlchemistsBandolier.activeNotice(potion, 0, 3).arguments().stream()
        .filter(argument -> argument.name().equals("potion")).findFirst().orElseThrow();
  }
}
