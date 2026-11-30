package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Crafting, third ability: Bundled Volley splits a shot with arrows from an off-hand bundle. */
class BundledVolleyTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeItem bundle;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillCrafting.class));
    archery = new Archery(bench);
    bundle = new FakeItem(Id.minecraft("bundle"), 1);
    bundle.setBundleContents(List.of(new FakeItem(ArrowShots.ARROW, 5)));
    bench.player.inventory().setOffHand(bundle);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theSecondLevelSplitsTwoWeakerArrowsFromTheBundle() {
    bench.ability("ranged", "crafting", AbilitySlot.THIRD, 2);

    FakeProjectile shot = archery.loose();

    List<FakeProjectile> extra = bench.player.launched();
    assertThat(extra).hasSize(2);
    assertThat(extra.get(0).damage()).isCloseTo(shot.damage() * 0.4D, within(1.0E-9D));
    assertThat(extra.get(0).velocity().x()).isNotZero();
    assertThat(arrowsIn(bench.player.inventory().offHand())).isEqualTo(3);
  }

  @Test
  void anEmptyBundleSplitsNothing() {
    bench.ability("ranged", "crafting", AbilitySlot.THIRD, 3);
    bundle.setBundleContents(List.of());
    bench.player.inventory().setOffHand(bundle);

    archery.loose();

    assertThat(bench.player.launched()).isEmpty();
  }

  @Test
  void withoutTheAbilityTheBundleStaysFull() {
    bench.kit.mutate("ranged", "crafting");

    archery.loose();

    assertThat(bench.player.launched()).isEmpty();
    assertThat(arrowsIn(bench.player.inventory().offHand())).isEqualTo(5);
  }

  private static int arrowsIn(ItemRef bundle) {
    int arrows = 0;
    for (ItemRef item : bundle.bundleContents().orElse(List.of())) {
      arrows += item.amount();
    }
    return arrows;
  }
}
