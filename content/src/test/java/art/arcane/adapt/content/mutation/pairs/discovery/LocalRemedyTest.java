package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Brewing, first ability: Local Remedy brews a potion on a first biome visit. */
class LocalRemedyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNewBiomeBrewsItsPotionIntoAnEmptyBottle() {
    LocalRemedy remedy = learn(1);
    bench.player.inventory().addItem(new FakeItem(Id.minecraft("glass_bottle"), 1));

    visit(remedy);

    assertThat(bench.count(Id.minecraft("potion"))).isEqualTo(1);
    assertThat(bench.count(Id.minecraft("glass_bottle"))).isZero();
  }

  @Test
  void eachBiomeGetsItsOwnRemedy() {
    assertThat(LocalRemedy.remedy("nether_wastes", 64)).isEqualTo("fire_resistance");
    assertThat(LocalRemedy.remedy("deep_ocean", 50)).isEqualTo("water_breathing");
    assertThat(LocalRemedy.remedy("dripstone_caves", 10)).isEqualTo("night_vision");
    assertThat(LocalRemedy.remedy("plains", 70)).isEqualTo("speed");
  }

  @Test
  void withoutABottleNothingIsBrewed() {
    LocalRemedy remedy = learn(3);

    visit(remedy);

    assertThat(bench.count(Id.minecraft("potion"))).isZero();
  }

  private LocalRemedy learn(int level) {
    bench.ability("discovery", "brewing", AbilitySlot.FIRST, level);
    return bench.handler("discovery", "brewing", AbilitySlot.FIRST, LocalRemedy.class);
  }

  private void visit(LocalRemedy remedy) {
    DiscoveryBench.seeded(bench, "local-remedy");
    remedy.onTick();
    bench.advance(2);
  }
}
