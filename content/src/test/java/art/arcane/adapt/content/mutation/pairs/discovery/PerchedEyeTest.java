package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Agility, second ability: Perched Eye outlines containers all around while latched. */
class PerchedEyeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillAgility.class));
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("stone"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aLatchedPlayerSeesAChestBehindThem() {
    PerchedEye eye = ability(1);
    bench.world.set(new BlockPos(-8, SignatureBench.Y, 0), FakeBlockState.of("chest"));
    latch();

    int before = bench.player.heardSounds().size();

    eye.onTick();
    bench.advance(2);

    assertThat(bench.player.heardSounds()).hasSizeGreaterThan(before);
  }

  @Test
  void theTopLevelReachesFarther() {
    PerchedEye eye = ability(3);
    bench.world.set(new BlockPos(-18, SignatureBench.Y, 0), FakeBlockState.of("spawner"));
    latch();

    int before = bench.player.heardSounds().size();

    eye.onTick();
    bench.advance(2);

    assertThat(bench.player.heardSounds()).hasSizeGreaterThan(before);
  }

  @Test
  void nothingShowsWhileNotLatched() {
    PerchedEye eye = ability(3);
    bench.world.set(new BlockPos(-8, SignatureBench.Y, 0), FakeBlockState.of("chest"));

    int before = bench.player.heardSounds().size();

    eye.onTick();
    bench.advance(2);

    assertThat(bench.player.heardSounds()).hasSize(before);
  }

  private PerchedEye ability(int level) {
    bench.ability("discovery", "agility", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "agility", AbilitySlot.SECOND, PerchedEye.class);
  }

  private void latch() {
    Skyrunner skyrunner = (Skyrunner) bench.registry.getAdaptation(Skyrunner.ID);
    skyrunner.latch.hold(bench.player, bench.world.blockAt(1, SignatureBench.Y, 0));
    bench.advance(1);
  }
}
