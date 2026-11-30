package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Discovery leading Chronos, second ability: Timeworn Relics stores time when you appraise a relic. */
class TimewornRelicsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillChronos.class));
    bench.player.inventory().setItem(9, ChronoTimeBottle.withStoredSeconds(0D));
    bench.player.holding(new FakeItem(Id.minecraft("music_disc_cat"), 1));
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void appraisingADiscStoresTime() {
    learn(1);

    DiscoveryBench.use(bench);

    assertThat(stored()).isCloseTo(30D, within(1.0E-6D));
  }

  @Test
  void theTopLevelStoresMore() {
    learn(3);

    DiscoveryBench.use(bench);

    assertThat(stored()).isCloseTo(90D, within(1.0E-6D));
  }

  @Test
  void anAppraisalWithoutExplorersLuckStoresNothing() {
    bench.ability("discovery", "chronos", AbilitySlot.SECOND, 3);

    DiscoveryBench.use(bench);

    assertThat(stored()).isZero();
  }

  private void learn(int level) {
    bench.ability("discovery", "chronos", AbilitySlot.SECOND, level);
    bench.upgrade("discovery", ExplorersLuck.class, 1);
  }

  private double stored() {
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && ChronoTimeBottle.isBindableItem(item)) {
        return ChronoTimeBottle.getStoredSeconds(item);
      }
    }
    return -1D;
  }
}
