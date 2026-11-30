package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Ranged, second ability: Recoil Throw pushes you back on a midair throw. */
class RecoilThrowTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aMidairThrowPushesYouBack() {
    axes.bench.ability("axes", "ranged", AbilitySlot.SECOND, 1);
    axes.bench.player.setOnGround(false);

    throwAxe();

    assertThat(axes.bench.player.velocity().z()).isNegative();
  }

  @Test
  void theTopLevelPushesTwiceAsFarAsTheFirst() {
    axes.bench.ability("axes", "ranged", AbilitySlot.SECOND, 3);
    axes.bench.player.setOnGround(false);

    throwAxe();

    RecoilThrow recoil = axes.bench.handler("axes", "ranged", AbilitySlot.SECOND, RecoilThrow.class);
    assertThat(recoil.getConfig().pushShareByLevel[2] / recoil.getConfig().pushShareByLevel[0]).isEqualTo(2D);
    assertThat(axes.bench.player.velocity().z()).isNegative();
  }

  @Test
  void aThrowFromTheGroundPushesNothing() {
    axes.bench.ability("axes", "ranged", AbilitySlot.SECOND, 3);

    throwAxe();

    assertThat(axes.bench.player.velocity().z()).isZero();
  }

  private void throwAxe() {
    axes.thrown("iron_axe");
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
