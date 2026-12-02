package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Discovery, first ability: Heirloom Crops banks yield per crop as you sweep it. */
class HeirloomCropsTest {
  private static final Id WHEAT = Id.minecraft("wheat");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBankedCropSweepsWithExtraYield() {
    HeirloomCrops heirloom = learn(1);
    heirloom.getConfig().perBank = 1;
    heirloom.getConfig().yieldPerBank = 1D;
    heirloom.getConfig().capByLevel = new double[]{1D, 1D, 1D};

    sweep(2);
    assertThat(bench.count(WHEAT)).isEqualTo(1);
    sweep(3);

    assertThat(bench.count(WHEAT)).isEqualTo(3);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theBankStopsAtTheLevelsCap() {
    HeirloomCrops heirloom = learn(3);
    heirloom.getConfig().perBank = 1;
    heirloom.getConfig().yieldPerBank = 1D;
    heirloom.getConfig().capByLevel = new double[]{0D, 0D, 0D};

    sweep(2);
    sweep(3);

    assertThat(bench.count(WHEAT)).isEqualTo(2);
  }

  @Test
  void withoutTheAbilitySweepsYieldTheSame() {
    bench.kit.mutate("herbalism", "discovery");
    HerbalismG2Tests.learnReplant(bench);

    sweep(2);
    sweep(3);

    assertThat(bench.count(WHEAT)).isEqualTo(2);
  }

  @Test
  void sweptProduceCarriesNoBankStampSoItStillStacks() {
    HeirloomCrops heirloom = learn(3);
    heirloom.getConfig().perBank = 1;
    List<ItemComponent.Definition<?>> stamped = new ArrayList<>();
    AdaptPorts.install(DeclaredContent.class, new DeclaredContent() {
      @Override
      public boolean registered() {
        return true;
      }

      @Override
      public <D> boolean writeComponent(ItemComponent.Definition<D> definition, ItemRef item, D data) {
        stamped.add(definition);
        return true;
      }
    });
    try {
      sweep(2);
      sweep(3);
    } finally {
      AdaptPorts.uninstall(DeclaredContent.class);
    }

    assertThat(stamped).doesNotContain(HerbalismDeclarations.HEIRLOOM_BANK);
  }

  private HeirloomCrops learn(int level) {
    bench.ability("herbalism", "discovery", AbilitySlot.FIRST, level);
    HerbalismG2Tests.learnReplant(bench);
    return bench.handler("herbalism", "discovery", AbilitySlot.FIRST, HeirloomCrops.class);
  }

  private void sweep(int x) {
    bench.world.set(new BlockPos(x, SignatureBench.Y - 1, 0), FakeBlockState.of("farmland"));
    bench.world.set(new BlockPos(x, SignatureBench.Y, 0), FakeBlockState.of("wheat").with("age", "7"));
    BlockRef crop = bench.world.blockAt(x, SignatureBench.Y, 0);
    bench.player.setCooldown(Id.minecraft("iron_hoe"), 0);
    HerbalismG2Tests.click(bench, crop);
  }
}
