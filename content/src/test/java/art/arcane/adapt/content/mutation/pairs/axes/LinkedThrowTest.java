package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillEnchanting;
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

/** Axes leading Enchanting, third ability: Linked Throw saves a Soul Linked axe a throw would break. */
class LinkedThrowTest {
  private static final Id AXE = Id.minecraft("iron_axe");
  private static final int DURABILITY = 250;

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aThrowThatWouldBreakALinkedAxeBringsItBackAfterFourSeconds() {
    learn(1);
    axes.bench.player.holding(axe(DURABILITY - 2, true));

    throwAtTheGround();
    axes.bench.advance(79);
    assertThat(axes.bench.player.inventory().mainHand().isEmpty()).isTrue();
    axes.bench.advance(1);

    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(AXE);
  }

  @Test
  void theSavedAxeKeepsOneDurabilityAndItsLink() {
    ItemRef saved = LinkedThrow.spared(axe(DURABILITY - 2, true));

    assertThat(saved.damage()).isEqualTo(DURABILITY - 1);
    assertThat(saved.data().has(EnchantingSoulVault.TOKEN_KEY)).isTrue();
  }

  @Test
  void theTopLevelBringsItBackInTwo() {
    learn(3);
    axes.bench.player.holding(axe(DURABILITY - 2, true));

    throwAtTheGround();
    axes.bench.advance(40);

    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(AXE);
  }

  @Test
  void anUnlinkedAxeStillBreaks() {
    learn(3);
    axes.bench.player.holding(axe(DURABILITY - 2, false));

    throwAtTheGround();
    axes.bench.advance(100);

    assertThat(axes.bench.count(AXE)).isZero();
  }

  @Test
  void aLinkedAxeWithDurabilityToSpareComesBackAtOnceAsAnyWorldsplitterThrow() {
    learn(1);
    axes.bench.player.holding(axe(0, true));

    throwAtTheGround();
    axes.bench.advance(1);

    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(AXE);
  }

  private void learn(int level) {
    axes.bench.ability("axes", "enchanting", AbilitySlot.THIRD, level);
    axes.bench.upgrade("axes", Worldsplitter.class, 1);
  }

  private void throwAtTheGround() {
    axes.land(axes.worldsplitterThrow(), axes.bench.world.blockAt(0, 60, 9));
  }

  private static ItemRef axe(int damage, boolean linked) {
    ItemRef axe = FakeItem.tool(AXE, DURABILITY);
    axe.setDamage(damage);
    if (linked) {
      axe.data().set(EnchantingSoulVault.TOKEN_KEY, "token");
    }
    return axe;
  }
}
