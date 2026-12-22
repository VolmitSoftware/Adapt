package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EquipmentSlot;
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

/** TragOul leading Crafting, first ability: Scrap Lance fires the dead mob's gear as a harder lance. */
class ScrapLanceTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<Mutations> parents;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillCrafting.class));
    parents = LanceTestKit.parents(Map.of(TragoulLance.ID, 1));
  }

  @AfterEach
  void stop() {
    parents.close();
    bench.close();
  }

  @Test
  void aKillOnAnArmedMobFiresItsSwordForTwentyFivePercentMore() {
    bench.ability("tragoul", "crafting", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("tragoul", "crafting", AbilitySlot.FIRST, ScrapLance.class)).isNotNull();
    FakeLiving armed = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    armed.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250));
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, armed, 2D);

    assertThat(target.damageTaken()).isCloseTo(2D * 3D * 1.25D, within(1.0E-9D));
  }

  @Test
  void theTopLevelHitsSeventyFivePercentHarder() {
    bench.ability("tragoul", "crafting", AbilitySlot.FIRST, 3);
    FakeLiving armed = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    armed.setEquipment(EquipmentSlot.HEAD, FakeItem.tool("iron_helmet", 165));
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, armed, 2D);

    assertThat(target.damageTaken()).isCloseTo(2D * 3D * 1.75D, within(1.0E-9D));
  }

  @Test
  void overkillOnASmallMobAddsNothingToTheLance() {
    bench.ability("tragoul", "crafting", AbilitySlot.FIRST, 3);
    FakeLiving armed = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    armed.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250));
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, armed, 100D, 4D);

    assertThat(target.damageTaken()).isCloseTo(4D * 3D * 1.75D, within(1.0E-9D));
  }

  @Test
  void aHeavyKillStartsFromTheCorpseLanceCap() {
    bench.ability("tragoul", "crafting", AbilitySlot.FIRST, 3);
    FakeLiving armed = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    armed.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250));
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, armed, 100D, 100D);

    assertThat(target.damageTaken()).isCloseTo(24D * 1.75D, within(1.0E-9D));
  }

  @Test
  void anUnarmedMobFiresNoScrapLance() {
    bench.ability("tragoul", "crafting", AbilitySlot.FIRST, 3);
    FakeLiving bare = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    FakeLiving target = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, bare, 2D);

    assertThat(target.damageTaken()).isZero();
  }
}
