package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.sword.SwordsPoisonedBlade;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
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

/** TragOul leading Swords, first ability: Blood Lance carries the held sword's poison onto its target. */
class BloodLanceTest {
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<Mutations> parents;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillSwords.class));
    parents = LanceTestKit.parents(Map.of(TragoulLance.ID, 1, SwordsPoisonedBlade.ID, 2));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    parents.close();
    bench.close();
  }

  @Test
  void theLanceCarriesThreeQuartersTheSwordsPoisonAtTheFirstLevel() {
    bench.ability("tragoul", "swords", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("tragoul", "swords", AbilitySlot.FIRST, BloodLance.class)).isNotNull();
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);
    target.setHealth(100D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 1D);

    assertThat(target.damageTaken()).isPositive();
    assertThat(target.effect(POISON).durationTicks()).isEqualTo((int) (poisonMillis() * 0.75D / 50L));
  }

  @Test
  void theTopLevelCarriesTheWholePoison() {
    bench.ability("tragoul", "swords", AbilitySlot.FIRST, 3);
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);
    target.setHealth(100D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 1D);

    assertThat(target.effect(POISON).durationTicks()).isEqualTo((int) (poisonMillis() / 50L));
  }

  @Test
  void withoutASwordInHandNoLanceFlies() {
    bench.ability("tragoul", "swords", AbilitySlot.FIRST, 3);
    bench.player.holding(FakeItem.empty());
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 1D);

    assertThat(target.damageTaken()).isZero();
  }

  private static long poisonMillis() {
    return PairAbility.owned(SwordsPoisonedBlade.ID, SwordsPoisonedBlade.class).getDurationOfEffect(2);
  }
}
