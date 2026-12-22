package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Rift, second ability: Long Chop takes the top log off a distant column. */
class LongChopTest {
  private static final Id LOG = Id.minecraft("oak_log");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillRift.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void cleaveReachesThroughOpenSpaceOnly() {
    axes.bench.ability("axes", "rift", AbilitySlot.SECOND, 3);
    axes.learn("axes", SunderingCleave.ID, SunderingCleave.class, 3);
    assertThat(AxesKit.cleaveRadius(axes.bench.player)).isEqualTo(9D);
    FakeLiving first = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    FakeLiving rear = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 8.5D);
    axes.bench.kit.hit(axes.bench.player, first, 9D, false);
    assertThat(rear.damageTaken()).isPositive();
  }

  @Test
  void aDistantColumnLosesItsTopLog() {
    axes.bench.ability("axes", "rift", AbilitySlot.SECOND, 1);
    column(6);

    reach();

    assertThat(axes.bench.world.blockAt(0, 64, 6).isAir()).isTrue();
    assertThat(axes.bench.world.blockAt(0, 63, 6).type()).isEqualTo(LOG);
  }

  @Test
  void aFarColumnNeedsAHigherLevel() {
    axes.bench.ability("axes", "rift", AbilitySlot.SECOND, 1);
    column(11);
    reach();
    assertThat(axes.bench.world.blockAt(0, 64, 11).type()).isEqualTo(LOG);

    axes.bench.kit.learn("axes", "rift", AbilitySlot.SECOND, 2);
    reach();
    assertThat(axes.bench.world.blockAt(0, 64, 11).isAir()).isTrue();
  }

  @Test
  void stoneIsNotChopped() {
    axes.bench.ability("axes", "rift", AbilitySlot.SECOND, 3);
    axes.bench.world.set(0, 62, 6, "stone");

    reach();

    assertThat(axes.bench.world.blockAt(0, 62, 6).isAir()).isFalse();
  }

  @Test
  void aClickPaperPostsOnADeniedBlockStillReaches() {
    axes.bench.ability("axes", "rift", AbilitySlot.SECOND, 1);
    column(6);

    axes.bench.adapt.post(Clicks.onDeniedBlock(axes.bench.player, Hand.MAIN_HAND, UseResult.DEFAULT));

    assertThat(axes.bench.world.blockAt(0, 64, 6).isAir()).isTrue();
  }

  @Test
  void aDeniedItemUseOnADeniedBlockDoesNotReach() {
    axes.bench.ability("axes", "rift", AbilitySlot.SECOND, 1);
    column(6);

    axes.bench.adapt.post(Clicks.onDeniedBlock(axes.bench.player, Hand.MAIN_HAND, UseResult.DENY));

    assertThat(axes.bench.world.blockAt(0, 64, 6).type()).isEqualTo(LOG);
  }

  private void column(int z) {
    for (int y = 61; y <= 64; y++) {
      axes.bench.world.set(0, y, z, "oak_log");
    }
  }

  private void reach() {
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        axes.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
