package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Brewing, third ability: Jet Wake shares your effects with players you jet past. */
class JetWakeTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillBrewing.class, "brewing");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aJetLandsTheEffect() {
    sea.ability(AbilitySlot.THIRD, 1, JetWake.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.bench.platform.host().effect(Id.minecraft("speed"), EffectCategory.BENEFICIAL, false);
    sea.drinkOwn(EffectInstance.of(Id.minecraft("speed"), 600, 1));
    FakePlayer ally = sea.bench.platform.player("Ally", 1.5D, SignatureBench.Y, 0.5D);
    sea.jet();
    sea.bench.advance(3);

    assertThat(ally.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(100);
  }

  @Test
  void anEffectFromSomeoneElsesPotionIsNotShared() {
    sea.ability(AbilitySlot.THIRD, 1, JetWake.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.bench.platform.host().effect(Id.minecraft("speed"), EffectCategory.BENEFICIAL, false);
    sea.bench.player.addEffect(EffectInstance.of(Id.minecraft("speed"), 600, 1));
    FakePlayer ally = sea.bench.platform.player("Ally", 1.5D, SignatureBench.Y, 0.5D);
    sea.jet();
    sea.bench.advance(3);

    assertThat(ally.hasEffect(Id.minecraft("speed"))).isFalse();
  }

  @Test
  void withoutMaelstromThereIsNoJet() {
    sea.ability(AbilitySlot.THIRD, 3, JetWake.class);
    sea.bench.platform.host().effect(Id.minecraft("speed"), EffectCategory.BENEFICIAL, false);
    sea.bench.player.addEffect(EffectInstance.of(Id.minecraft("speed"), 600, 1));
    FakePlayer ally = sea.bench.platform.player("Ally", 1.5D, SignatureBench.Y, 0.5D);
    sea.jet();
    sea.bench.advance(3);

    assertThat(ally.hasEffect(Id.minecraft("speed"))).isFalse();
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsNothing() {
    sea.mutateOnly();
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.bench.platform.host().effect(Id.minecraft("speed"), EffectCategory.BENEFICIAL, false);
    sea.bench.player.addEffect(EffectInstance.of(Id.minecraft("speed"), 600, 1));
    FakePlayer ally = sea.bench.platform.player("Ally", 1.5D, SignatureBench.Y, 0.5D);
    sea.jet();
    sea.bench.advance(3);

    assertThat(ally.hasEffect(Id.minecraft("speed"))).isFalse();
  }
}
