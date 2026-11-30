package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillStealth;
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

/** Stealth leading Brewing, second ability: Laced Smoke mixes a lingering potion into the cloud. */
class LacedSmokeTest {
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

  private static final Id POISON = Id.minecraft("poison");

  @Test
  void aLingeringPotionInTheOtherHandDosesTheMobsInsideAtFortyPercent() {
    bench.ability("stealth", "brewing", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "brewing", AbilitySlot.SECOND, LacedSmoke.class)).isNotNull();
    StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    bench.player.setEquipment(EquipmentSlot.OFF_HAND, potion());

    PairTests.throwPellet(bench, "gunpowder");

    assertThat(mob.effect(POISON).durationTicks()).isEqualTo(80);
    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void withoutAPotionNothingIsMixedIn() {
    bench.ability("stealth", "brewing", AbilitySlot.SECOND, 3);
    StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);

    PairTests.throwPellet(bench, "gunpowder");

    assertThat(mob.hasEffect(POISON)).isFalse();
  }

  private ItemRef potion() {
    ItemRef potion = bench.platform.host().items().create(Id.minecraft("lingering_potion"));
    potion.setPotionContents(PotionContents.of(null).withCustomEffects(List.of(EffectInstance.of(POISON, 200, 0))));
    return potion;
  }
}
