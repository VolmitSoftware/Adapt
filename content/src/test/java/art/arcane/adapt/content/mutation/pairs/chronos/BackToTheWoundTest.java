package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Hunter, first ability: a clock click pulls a trailed mob back to where you wounded it. */
class BackToTheWoundTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private RecallKitBench clicks;
  private FakeLiving prey;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillHunter.class));
    clicks = new RecallKitBench(bench);
    prey = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    bench.platform.host().track(prey);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aWallBuiltOverTheOriginalWoundStopsTheRecall() {
    bench.ability("chronos", "hunter", AbilitySlot.FIRST, 3);
    bench.upgrade("hunter", StalkersTrail.class, 1);
    bench.kit.hit(bench.player, prey, 15D, false);
    prey.moveTo(new Loc(bench.world, 12.5D, SignatureBench.Y, 0.5D));
    bench.world.set(3, SignatureBench.Y, 0, "stone");
    clock();
    assertThat(prey.location().x()).isEqualTo(12.5D);
  }

  @Test
  void aClockClickPullsTheWoundedMobBackOnce() {
    bench.ability("chronos", "hunter", AbilitySlot.FIRST, 1);
    bench.upgrade("hunter", StalkersTrail.class, 1);
    assertThat(bench.handler("chronos", "hunter", AbilitySlot.FIRST, BackToTheWound.class)).isNotNull();
    bench.kit.hit(bench.player, prey, 15D, false);
    prey.moveTo(new Loc(bench.world, 12.5D, SignatureBench.Y, 0.5D));

    clock();

    assertThat(prey.location().x()).isEqualTo(3.5D);
    prey.moveTo(new Loc(bench.world, 12.5D, SignatureBench.Y, 0.5D));
    clock();
    assertThat(prey.location().x()).isEqualTo(12.5D);
  }

  @Test
  void aMobWithoutALiveTrailStaysPut() {
    bench.ability("chronos", "hunter", AbilitySlot.FIRST, 3);
    bench.upgrade("hunter", StalkersTrail.class, 1);
    bench.kit.hit(bench.player, prey, 1D, false);
    prey.moveTo(new Loc(bench.world, 12.5D, SignatureBench.Y, 0.5D));

    clock();

    assertThat(prey.location().x()).isEqualTo(12.5D);
  }

  @Test
  void aMobBeyondTheFirstLevelReachStaysPut() {
    bench.ability("chronos", "hunter", AbilitySlot.FIRST, 1);
    bench.upgrade("hunter", StalkersTrail.class, 1);
    bench.kit.hit(bench.player, prey, 15D, false);
    prey.moveTo(new Loc(bench.world, 20.5D, SignatureBench.Y, 0.5D));

    clock();

    assertThat(prey.location().x()).isEqualTo(20.5D);
  }

  private void clock() {
    bench.player.holding(new FakeItem(RecallKitBench.CLOCK, 1));
    clicks.click(InteractAction.RIGHT_CLICK_AIR);
    bench.advance(2);
  }
}
