package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.AttributeOperation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Agility, third ability: Focused Plating holds Armor-Up armor through a duel. */
class FocusedPlatingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theArmorYouRanInWithIsHeldUpToTheCapWhileTheDuelLasts() {
    bench.ability("swords", "agility", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("swords", "agility", AbilitySlot.THIRD, FocusedPlating.class)).isNotNull();
    DuelBenches.duelist(bench, 1);
    plating(3D);
    DuelMob foe = DuelMob.monster(bench.world, 2.5D, 0.5D);

    bench.kit.hit(bench.player, foe, 4D, false);
    plating(0.5D);
    bench.advance(12);

    assertThat(bench.player.attributeValue(Attributes.ARMOR)).isCloseTo(1D + 2D, within(1.0E-6D));
  }

  @Test
  void theHoldLetsGoWhenTheDuelEnds() {
    bench.ability("swords", "agility", AbilitySlot.THIRD, 3);
    DuelBenches.duelist(bench, 1);
    plating(3D);
    DuelMob foe = DuelMob.monster(bench.world, 2.5D, 0.5D);
    bench.kit.hit(bench.player, foe, 4D, false);
    plating(0.5D);
    bench.advance(12);
    assertThat(bench.player.attributeValue(Attributes.ARMOR)).isCloseTo(1D + 3D, within(1.0E-6D));

    DuelMob.monster(bench.world, -2.5D, 0.5D);
    bench.advance(12);

    assertThat(bench.player.attributeValue(Attributes.ARMOR)).isCloseTo(1D + 0.5D, within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityArmorUpDrainsAsUsual() {
    bench.kit.mutate("swords", "agility");
    DuelBenches.duelist(bench, 1);
    plating(3D);
    DuelMob foe = DuelMob.monster(bench.world, 2.5D, 0.5D);

    bench.kit.hit(bench.player, foe, 4D, false);
    plating(0.5D);
    bench.advance(12);

    assertThat(bench.player.attributeValue(Attributes.ARMOR)).isCloseTo(1D + 0.5D, within(1.0E-6D));
  }

  private void plating(double armor) {
    AdaptAttributeService.get().apply(bench.player, AgilityArmorUp.ID.toString(), "plating", Attributes.ARMOR, armor,
        AttributeOperation.ADD_VALUE);
    bench.advance(1);
  }
}
