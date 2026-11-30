package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.tragoul.TragoulPlagueBearer;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Brewing, first ability: Plague Vintner passes a corpse's harmful effects on. */
class PlagueVintnerTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<Mutations> parents;
  private List<FakeLiving> crowd;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillBrewing.class));
    parents = LanceTestKit.parents(Map.of(TragoulPlagueBearer.ID, 1));
    bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    crowd = List.of(MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D),
        MutationKit.zombie(bench.world, 5.5D, SignatureBench.Y, 0.5D),
        MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D),
        MutationKit.zombie(bench.world, 7.5D, SignatureBench.Y, 0.5D),
        MutationKit.zombie(bench.world, 8.5D, SignatureBench.Y, 0.5D));
  }

  @AfterEach
  void stop() {
    parents.close();
    bench.close();
  }

  @Test
  void aSlowedCorpsePassesThirtyPercentToTheTwoNearestMobs() {
    bench.ability("tragoul", "brewing", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("tragoul", "brewing", AbilitySlot.FIRST, PlagueVintner.class)).isNotNull();

    LanceTestKit.kill(bench, sick(SLOWNESS), 2D);

    assertThat(crowd.get(0).effect(SLOWNESS).durationTicks()).isEqualTo(60);
    assertThat(crowd.get(1).hasEffect(SLOWNESS)).isTrue();
    assertThat(crowd.get(2).hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theTopLevelPassesSeventyPercentToFourMobs() {
    bench.ability("tragoul", "brewing", AbilitySlot.FIRST, 3);

    LanceTestKit.kill(bench, sick(SLOWNESS), 2D);

    assertThat(crowd.get(3).effect(SLOWNESS).durationTicks()).isEqualTo(140);
    assertThat(crowd.get(4).hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void poisonIsLeftToPlagueBearer() {
    bench.ability("tragoul", "brewing", AbilitySlot.FIRST, 3);

    LanceTestKit.kill(bench, sick(POISON), 2D);

    assertThat(crowd.get(0).hasEffect(POISON)).isFalse();
  }

  private FakeLiving sick(Id effect) {
    FakeLiving corpse = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    corpse.addEffect(EffectInstance.of(effect, 200, 0));
    return corpse;
  }
}
