package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Taming, first ability: Pack Scouts outlines chests near your pets. */
class PackScoutsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillTaming.class));
    bench.world.set(new BlockPos(30, SignatureBench.Y, 0), FakeBlockState.of("chest"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aChestNearAPetIsOutlined() {
    PackScouts scouts = learn(1);
    DiscoveryMob.pet(bench, bench.player, 26.5D, 0.5D);

    scouts.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void theTopLevelScoutsWithMorePets() {
    PackScouts scouts = learn(3);

    assertThat(scouts.pets(3)).isEqualTo(4);
    assertThat(scouts.reach(3)).isGreaterThan(scouts.reach(1));
  }

  @Test
  void withoutPetsNothingIsScouted() {
    PackScouts scouts = learn(3);

    scouts.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  private PackScouts learn(int level) {
    bench.ability("discovery", "taming", AbilitySlot.FIRST, level);
    return bench.handler("discovery", "taming", AbilitySlot.FIRST, PackScouts.class);
  }
}
