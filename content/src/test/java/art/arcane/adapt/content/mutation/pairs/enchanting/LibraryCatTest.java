package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Taming, second ability: Library Cat adds bookshelf power from a sitting cat. */
class LibraryCatTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void aSittingCatRaisesTheOffersAtTheFirstLevel() {
    bench.ability("enchanting", "taming", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "taming", AbilitySlot.SECOND, LibraryCat.class)).isNotNull();
    cat(true);

    assertThat(offerCost()).isEqualTo(6);
  }

  @Test
  void theTopLevelAddsThreePower() {
    bench.ability("enchanting", "taming", AbilitySlot.SECOND, 3);
    cat(true);

    assertThat(offerCost()).isEqualTo(8);
  }

  @Test
  void aStandingCatAddsNothing() {
    bench.ability("enchanting", "taming", AbilitySlot.SECOND, 3);
    cat(false);

    assertThat(offerCost()).isEqualTo(5);
  }

  private void cat(boolean sitting) {
    TestMob cat = TestMob.spawn(bench.platform, "cat", 3D, 1D);
    cat.setTameOwner(bench.player.uuid());
    bench.platform.host().animals().setSitting(cat, sitting);
  }

  private int offerCost() {
    PrepareItemEnchantEvent e = Moves.prepare(bench, FakeItem.tool("iron_pickaxe", 250),
        new EnchantOffer(Id.minecraft("efficiency"), 1, 5));
    return e.offers().getFirst().cost();
  }
}
