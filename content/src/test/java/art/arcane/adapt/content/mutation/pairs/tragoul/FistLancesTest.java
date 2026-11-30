package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLance;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedComboChain;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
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
    parents = LanceTestKit.parents(Map.of(TragoulLance.ID, 1, UnarmedComboChain.ID, 1));
  }

  @AfterEach
  void stop() {
    parents.close();
    bench.close();
  }

  @Test
  void aBareHandKillMidComboAddsHalfADamagePerStack() {
    bench.ability("tragoul", "unarmed", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "unarmed", AbilitySlot.SECOND, FistLances.class)).isNotNull();
    combo(3);
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 1D);

    assertThat(target.damageTaken()).isCloseTo(3D + 1.5D, within(1.0E-9D));
  }

  @Test
  void theTopLevelAddsAWholeDamagePerStack() {
    bench.ability("tragoul", "unarmed", AbilitySlot.SECOND, 3);
    combo(3);
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D), 1D);

    assertThat(target.damageTaken()).isCloseTo(3D + 3D, within(1.0E-9D));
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
    UnarmedComboChain chain = PairAbility.owned(UnarmedComboChain.ID, UnarmedComboChain.class);
    for (int hit = 0; hit < stacks; hit++) {
      chain.combo.build(bench.player, 10, 3_000L, System.currentTimeMillis());
    }
  }
}
