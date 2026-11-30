package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsHeirloomEdge;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.item.ItemRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Discovery, first ability: Storied Blade pays more for each new species an heirloom kills. */
class StoriedBladeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillDiscovery.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstKillOfASpeciesBanksExtraHeirloomDamage() {
    learn(1);
    ItemRef sword = heirloom();

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(sword.data().getOrDefault(SwordsHeirloomEdge.BONUS_KEY, 0D)).isGreaterThan(0D);
    assertThat(sword.data().get(StoriedBlade.SPECIES_KEY)).contains("zombie");
  }

  @Test
  void aSecondKillOfTheSameSpeciesBanksNothingMore() {
    learn(3);
    ItemRef sword = heirloom();
    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));
    double first = sword.data().getOrDefault(SwordsHeirloomEdge.BONUS_KEY, 0D);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 1.5D));

    assertThat(sword.data().getOrDefault(SwordsHeirloomEdge.BONUS_KEY, 0D)).isEqualTo(first);
  }

  @Test
  void anOrdinarySwordKeepsNoStory() {
    learn(3);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(bench.player.inventory().mainHand().data().has(StoriedBlade.SPECIES_KEY)).isFalse();
  }

  private void learn(int level) {
    bench.ability("swords", "discovery", AbilitySlot.FIRST, level);
    assertThat(bench.handler("swords", "discovery", AbilitySlot.FIRST, StoriedBlade.class)).isNotNull();
    SwordsHeirloomEdge heirloom = PairAbility.owned(SwordsHeirloomEdge.ID, SwordsHeirloomEdge.class);
    Kills.original(bench, "swords", SwordsHeirloomEdge.ID, SwordsHeirloomEdge.class, heirloom.getMaxLevel());
  }

  private ItemRef heirloom() {
    ItemRef sword = bench.player.inventory().mainHand();
    sword.data().set(SwordsHeirloomEdge.FLAG_KEY, (byte) 1);
    return sword;
  }
}
