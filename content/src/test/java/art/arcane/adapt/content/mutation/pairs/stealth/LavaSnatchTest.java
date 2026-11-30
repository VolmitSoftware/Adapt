package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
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

/** Stealth leading Nether, second ability: Lava Snatch pulls burning drops to you. */
class LavaSnatchTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBurningDropIsPulledWhileYouSneak() {
    bench.ability("stealth", "nether", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "nether", AbilitySlot.SECOND, LavaSnatch.class)).isNotNull();
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 1.5D);
    drop.setFireTicks(40);
    bench.player.setSneaking(true);

    PairTests.move(bench, 0D);

    assertThat(bench.player.inventory().contains(Id.minecraft("diamond"), 1)).isTrue();
  }

  @Test
  void aDropOnDryGroundIsLeftToItemSnatch() {
    bench.ability("stealth", "nether", AbilitySlot.SECOND, 3);
    PairTests.drop(bench, "diamond", 1, 3.5D);
    bench.player.setSneaking(true);

    PairTests.move(bench, 0D);

    assertThat(bench.player.inventory().contains(Id.minecraft("diamond"), 1)).isFalse();
  }
}
