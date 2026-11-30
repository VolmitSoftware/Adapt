package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Brewing, first ability: Coated Ambush coats an unseen hit with your off hand potion. */
class CoatedAmbushTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id WEAKNESS = Id.minecraft("weakness");

  @Test
  void anUnseenHitUsesThePotionAtOneAndAHalfTimesItsDuration() {
    bench.ability("stealth", "brewing", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "brewing", AbilitySlot.FIRST, CoatedAmbush.class)).isNotNull();
    holdPotion();
    PairTests.unseen(bench);
    StealthPairMob mob = PairTests.mob(bench);

    bench.kit.hit(bench.player, mob, 1D, false);

    assertThat(mob.effect(WEAKNESS).durationTicks()).isEqualTo(300);
    assertThat(bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("glass_bottle"));
  }

  @Test
  void aSeenHitKeepsThePotion() {
    bench.ability("stealth", "brewing", AbilitySlot.FIRST, 3);
    holdPotion();
    StealthPairMob mob = PairTests.mob(bench);

    bench.kit.hit(bench.player, mob, 1D, false);

    assertThat(mob.hasEffect(WEAKNESS)).isFalse();
    assertThat(bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("potion"));
  }

  private void holdPotion() {
    bench.platform.host().effect(WEAKNESS, EffectCategory.HARMFUL, false);
    ItemRef potion = bench.platform.host().items().create(Id.minecraft("potion"));
    potion.setPotionContents(PotionContents.of(null).withCustomEffects(List.of(EffectInstance.of(WEAKNESS, 200, 0))));
    bench.player.setEquipment(EquipmentSlot.OFF_HAND, potion);
  }
}
