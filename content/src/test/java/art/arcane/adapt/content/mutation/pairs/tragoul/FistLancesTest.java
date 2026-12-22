package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLance;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.content.skill.SkillUnarmed;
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
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Unarmed, second ability: Fist Lances carry the combo into the lance. */
class FistLancesTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<Mutations> parents;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillUnarmed.class));
    parents = LanceTestKit.parents(Map.of(TragoulLance.ID, 1, UnbrokenCombo.ID, 1));
  }

  @AfterEach
  void stop() {
    parents.close();
    bench.close();
  }

  @Test
  void aBareHandKillMidComboAddsThreeQuartersOfADamagePerStack() {
    bench.ability("tragoul", "unarmed", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "unarmed", AbilitySlot.SECOND, FistLances.class)).isNotNull();
    combo(3);
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 1D);

    assertThat(target.damageTaken()).isCloseTo(3D + 2.25D, within(1.0E-9D));
  }

  @Test
  void theTopLevelAddsOneAndAQuarterDamagePerStack() {
    bench.ability("tragoul", "unarmed", AbilitySlot.SECOND, 3);
    combo(3);
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 1D);

    assertThat(target.damageTaken()).isCloseTo(3D + 3.75D, within(1.0E-9D));
  }

  @Test
  void aSwordKillFiresNoFistLance() {
    bench.ability("tragoul", "unarmed", AbilitySlot.SECOND, 3);
    combo(3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 1D);

    assertThat(target.damageTaken()).isZero();
  }

  private void combo(int stacks) {
    assertThat(bench.upgrade("unarmed", UnbrokenCombo.class, 1).addStacks(bench.player, stacks)).isTrue();
  }
}
