package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

class HerbalismLuckPlacedTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class));
    HerbalismLuck luck = luck();
    luck.getConfig().lowChance = 100D;
    luck.getConfig().highChance = 100D;
    bench.profile.getData().getSkillLine("herbalism").setAdaptation(luck, 7);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aWildFlowerRollsTheLuckyDrop() {
    breakFlower();

    assertThat(spawned()).isEqualTo(1);
  }

  @Test
  void aFlowerThePlayerPlacedRollsNothing() {
    try (MockedStatic<Mutations> mutations = mockStatic(Mutations.class, CALLS_REAL_METHODS)) {
      mutations.when(() -> Mutations.farmed(any(BlockRef.class))).thenReturn(true);
      breakFlower();
    }

    assertThat(spawned()).isZero();
  }

  private HerbalismLuck luck() {
    for (Adaptation<?> adaptation : bench.registry.getSkill("herbalism").getAdaptations()) {
      if (adaptation instanceof HerbalismLuck luck) {
        return luck;
      }
    }
    throw new IllegalStateException("Herbalist's Luck is not registered");
  }

  private void breakFlower() {
    BlockRef block = bench.world.blockAt(2, SignatureBench.Y, 0);
    bench.adapt.post(new BlockDropItemEvent(bench.player, block, FakeBlockState.of("poppy"), List.of()));
  }

  private long spawned() {
    return bench.world.items().stream().filter(FakeItemEntity::isValid).count();
  }
}
