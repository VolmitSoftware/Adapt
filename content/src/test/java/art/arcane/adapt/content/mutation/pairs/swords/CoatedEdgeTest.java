package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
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

/** Swords leading Brewing, first ability: Coated Edge lands part of an off-hand potion with each sword hit. */
class CoatedEdgeTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id REGENERATION = Id.minecraft("regeneration");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillBrewing.class));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(REGENERATION, EffectCategory.BENEFICIAL, false);
    bench.platform.host().potion(POISON, EffectInstance.of(POISON, 900, 0));
    bench.platform.host().potion(REGENERATION, EffectInstance.of(REGENERATION, 900, 0));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHitLandsATenthOfThePoisonAtTheFirstLevel() {
    learn(1);
    offHand(POISON);
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(90);
  }

  @Test
  void theTopLevelLandsAFifth() {
    learn(3);
    offHand(POISON);
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(180);
  }

  @Test
  void thePotionIsUsedUpAfterFiveHits() {
    learn(1);
    offHand(POISON);
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);

    for (int i = 0; i < 4; i++) {
      bench.kit.hit(bench.player, zombie, 2D, false);
    }
    assertThat(bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("potion"));
    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("glass_bottle"));
  }

  @Test
  void aHelpfulPotionCoatsNothing() {
    learn(3);
    offHand(REGENERATION);
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.hasEffect(REGENERATION)).isFalse();
    assertThat(bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("potion"));
  }

  private void offHand(Id potion) {
    FakeItem item = FakeItem.of("potion");
    item.setPotionContents(PotionContents.of(potion));
    bench.player.inventory().setOffHand(item);
  }

  private void learn(int level) {
    bench.ability("swords", "brewing", AbilitySlot.FIRST, level);
    assertThat(bench.handler("swords", "brewing", AbilitySlot.FIRST, CoatedEdge.class)).isNotNull();
  }
}
