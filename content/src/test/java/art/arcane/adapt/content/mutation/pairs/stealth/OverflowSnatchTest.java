package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/** Stealth leading Golemancy, second ability: Overflow Snatch sends drops to your Gatherer golem when you are full. */
class OverflowSnatchTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillGolemancy.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void withAFullInventoryDropsGoToYourGathererGolem() {
    bench.ability("stealth", "golemancy", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "golemancy", AbilitySlot.SECOND, OverflowSnatch.class)).isNotNull();
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle gatherer = golems.golem(6D);
      when(gatherer.core()).thenReturn(GolemCoreType.GATHERER);
      fill();
      FakeItemEntity drop = PairTests.drop(bench, "emerald", 1, 1D);
      bench.player.setSneaking(true);

      PairTests.move(bench, 0D);

      assertThat(drop.location().x()).isEqualTo(gatherer.entity().location().x());
    }
  }

  @Test
  void fullStorageCountsAsFullWithEmptyArmorAndEquipmentSlots() {
    bench.ability("stealth", "golemancy", AbilitySlot.SECOND, 1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle gatherer = golems.golem(6D);
      when(gatherer.core()).thenReturn(GolemCoreType.GATHERER);
      for (int slot = 0; slot < 36; slot++) {
        bench.player.inventory().setItem(slot, bench.platform.host().items().create(Id.minecraft("cobblestone")).copyWithAmount(64));
      }
      FakeItemEntity drop = PairTests.drop(bench, "emerald", 1, 1D);
      bench.player.setSneaking(true);

      PairTests.move(bench, 0D);

      assertThat(drop.location().x()).isEqualTo(gatherer.entity().location().x());
    }
  }

  @Test
  void withRoomLeftTheDropStays() {
    bench.ability("stealth", "golemancy", AbilitySlot.SECOND, 3);
    try (PairGolems golems = new PairGolems(bench)) {
      when(golems.golem(6D).core()).thenReturn(GolemCoreType.GATHERER);
      FakeItemEntity drop = PairTests.drop(bench, "emerald", 1, 1D);
      bench.player.setSneaking(true);

      PairTests.move(bench, 0D);

      assertThat(drop.location().x()).isEqualTo(1.5D);
    }
  }

  private void fill() {
    int size = bench.player.inventory().size();
    for (int slot = 0; slot < size; slot++) {
      bench.player.inventory().setItem(slot, bench.platform.host().items().create(Id.minecraft("cobblestone")).copyWithAmount(64));
    }
  }
}
