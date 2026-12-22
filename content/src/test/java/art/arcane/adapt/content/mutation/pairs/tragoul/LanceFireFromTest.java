package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.sword.SwordsPoisonedBlade;
import art.arcane.adapt.content.adaptation.tragoul.PairLanceChain;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

/** A pair lance fired from a spot with no corpse, as a block-bound ability fires it. */
class LanceFireFromTest {
  private static final Id ORIGIN = Id.adapt("test/block_lance");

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
  void theLanceFliesFromTheSpotAndHurtsTheTarget() {
    bench.ability("tragoul", "swords", AbilitySlot.FIRST, 1);
    BloodLance lance = bench.handler("tragoul", "swords", AbilitySlot.FIRST, BloodLance.class);
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);
    target.setHealth(20D);

    boolean sent = lance.fireFrom(bench.player, new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D), target, 4D, ORIGIN);
    bench.advance(LanceAbility.DELAY_TICKS + 1);

    assertThat(sent).isTrue();
    assertThat(target.damageTaken()).isCloseTo(4D, within(1.0E-9D));
    assertThat(PairLanceChain.generation(target)).isZero();
  }

  @Test
  void aKillCarriesTheTopGenerationAndFiresNoLance() {
    bench.ability("tragoul", "swords", AbilitySlot.FIRST, 1);
    BloodLance lance = bench.handler("tragoul", "swords", AbilitySlot.FIRST, BloodLance.class);
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);
    target.setHealth(3D);

    lance.fireFrom(bench.player, new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D), target, 4D, ORIGIN);
    bench.advance(LanceAbility.DELAY_TICKS + 1);

    assertThat(target.isDead()).isTrue();
    assertThat(PairLanceChain.generation(target)).isEqualTo(PairLanceChain.MAX_GENERATION);
    assertThat(PairLanceChain.origin(target)).isEqualTo(ORIGIN);
    assertThat(PairLanceChain.mayFollowUp(target)).isFalse();
  }

  @Test
  void nothingIsSentWithoutTheAbilityOrAHurtableTarget() {
    BloodLance lance = bench.ability("tragoul", "swords", AbilitySlot.FIRST, 1) == null ? null
        : bench.handler("tragoul", "swords", AbilitySlot.FIRST, BloodLance.class);
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);
    Loc from = new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    assertThat(lance.fireFrom(bench.player, from, target, 0D, ORIGIN)).isFalse();
    assertThat(lance.fireFrom(bench.player, from, bench.player, 4D, ORIGIN)).isFalse();
    target.setHealth(0D);
    assertThat(lance.fireFrom(bench.player, from, target, 4D, ORIGIN)).isFalse();
  }
}
