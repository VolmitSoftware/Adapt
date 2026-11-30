package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Enchanting, third ability: Linked Throw brings a Soul Linked axe back after a miss. */
class LinkedThrowTest {
  private static final Id AXE = Id.minecraft("iron_axe");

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
  void aLinkedAxeThatMissesComesBackAfterFourSeconds() {
    axes.bench.ability("axes", "enchanting", AbilitySlot.THIRD, 1);

    axes.land(linked(), axes.bench.world.blockAt(0, 62, 9));
    axes.bench.advance(79);
    assertThat(axes.bench.player.inventory().mainHand().isEmpty()).isTrue();
    axes.bench.advance(1);

    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(AXE);
  }

  @Test
  void theTopLevelBringsItBackInTwo() {
    axes.bench.ability("axes", "enchanting", AbilitySlot.THIRD, 3);

    axes.land(linked(), axes.bench.world.blockAt(0, 62, 9));
    axes.bench.advance(40);

    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(AXE);
  }

  @Test
  void anUnlinkedAxeStaysWhereItLanded() {
    axes.bench.ability("axes", "enchanting", AbilitySlot.THIRD, 3);

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));
    axes.bench.advance(100);

    assertThat(axes.bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  private ProjectileRef linked() {
    ProjectileRef ball = axes.stamped(8D);
    ItemRef look = ball.item();
    look.data().set(EnchantingSoulVault.TOKEN_KEY, "token");
    ball.setItem(look);
    return ball;
  }
}
