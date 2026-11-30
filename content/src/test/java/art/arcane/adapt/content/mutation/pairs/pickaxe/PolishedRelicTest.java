package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeGemPolish;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillPickaxes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Discovery, second ability: Polished Relic pays an appraisal for a polished head. */
class PolishedRelicTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillDiscovery.class));
    bench.kit.mutate("pickaxe", "discovery");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", PickaxeGemPolish.class, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPolishedHeadPaysTheAppraisalAtOnce() {
    bench.kit.learn("pickaxe", "discovery", AbilitySlot.SECOND, 1);
    PickaxeKit.learn(bench, "discovery", ExplorersLuck.class, 1);

    bench.breakBlock(bench.world.set(2, 60, 2, "zombie_head").blockAt(2, 60, 2));

    assertThat(bench.world.experience()).contains(12);
  }

  @Test
  void withoutRelicAppraiserNoAppraisalIsPaid() {
    bench.kit.learn("pickaxe", "discovery", AbilitySlot.SECOND, 3);

    bench.breakBlock(bench.world.set(2, 60, 2, "zombie_head").blockAt(2, 60, 2));

    assertThat(bench.world.experience()).doesNotContain(20);
  }
}
