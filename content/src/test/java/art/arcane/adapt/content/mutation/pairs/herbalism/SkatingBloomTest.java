package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.adaptation.kinetics.KineticsSurfaceSkate;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Kinetics, third ability: Skating Bloom grows the crops you skate past. */
class SkatingBloomTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillKinetics.class));
    bench.player.setFoodLevel(20);
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void skatingPastACropGrowsItAStep() {
    learn(1);
    BlockRef beside = HerbalismG1Fixtures.wheat(bench, 2, 61, 0, 0);
    BlockRef wide = HerbalismG1Fixtures.wheat(bench, 3, 61, 0, 0);

    skate();

    assertThat(beside.state().age()).isEqualTo(1);
    assertThat(wide.state().age()).isZero();
  }

  @Test
  void theTopLevelGrowsTwoStepsOverAWiderPath() {
    learn(3);
    BlockRef wide = HerbalismG1Fixtures.wheat(bench, 4, 61, 0, 0);

    skate();

    assertThat(wide.state().age()).isEqualTo(2);
  }

  @Test
  void walkingGrowsNothing() {
    learn(3);
    bench.player.setSprinting(false);
    BlockRef beside = HerbalismG1Fixtures.wheat(bench, 2, 61, 0, 0);

    skate();

    assertThat(beside.state().age()).isZero();
  }

  @Test
  void withSurfaceSkateArmedSkatingWithoutSprintingGrowsACrop() {
    KineticsSurfaceSkate skate = learn(1);
    PlayerPreferences.set(skate, bench.profile, KineticsSurfaceSkate.CONTROL, KineticsSurfaceSkate.Control.ARMED);
    bench.player.setSprinting(false);
    BlockRef beside = HerbalismG1Fixtures.wheat(bench, 2, 61, 0, 0);

    skate();

    assertThat(beside.state().age()).isEqualTo(1);
  }

  private KineticsSurfaceSkate learn(int level) {
    bench.ability("herbalism", "kinetics", AbilitySlot.THIRD, level);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    return HerbalismG1Fixtures.parent(bench, "kinetics", KineticsSurfaceSkate.class, 1);
  }

  private void skate() {
    bench.adapt.post(new PlayerMoveEvent(bench.player, new Loc(bench.world, 0.5D, 61D, 0.5D),
        new Loc(bench.world, 1.5D, 61D, 0.5D)));
  }
}
