package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Axes, first ability: sneak and click a clock to rewind the last thrown axe into your hand. */
class RewoundThrowTest {
  private static final Id IRON_AXE = Id.minecraft("iron_axe");

  @TempDir
  Path data;

  private SignatureBench bench;
  private RecallKitBench clicks;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillAxes.class));
    clicks = new RecallKitBench(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRewindClearsTheThrowCooldown() {
    bench.ability("chronos", "axes", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("chronos", "axes", AbilitySlot.FIRST, RewoundThrow.class)).isNotNull();
    bench.upgrade("axes", Worldsplitter.class, 1);
    throwAndLand(10.5D);
    assertThat(bench.player.hasCooldown(IRON_AXE)).isTrue();

    assertThat(rewind().useItem()).isEqualTo(UseResult.DENY);

    assertThat(bench.player.hasCooldown(IRON_AXE)).isFalse();
  }

  @Test
  void aThrowBeyondTheFirstLevelReachKeepsItsCooldown() {
    bench.ability("chronos", "axes", AbilitySlot.FIRST, 1);
    bench.upgrade("axes", Worldsplitter.class, 1);
    throwAndLand(20.5D);

    assertThat(rewind().useItem()).isEqualTo(UseResult.DEFAULT);

    assertThat(bench.player.hasCooldown(IRON_AXE)).isTrue();
  }

  @Test
  void withoutAThrowTheClockClickIsLeftAlone() {
    bench.ability("chronos", "axes", AbilitySlot.FIRST, 3);

    assertThat(rewind().useItem()).isEqualTo(UseResult.DEFAULT);
  }

  @Test
  void aClockClickPaperPostsOnADeniedBlockStillRewinds() {
    bench.ability("chronos", "axes", AbilitySlot.FIRST, 1);
    bench.upgrade("axes", Worldsplitter.class, 1);
    throwAndLand(10.5D);

    assertThat(rewindOnDeniedBlock(UseResult.DEFAULT).useItem()).isEqualTo(UseResult.DENY);

    assertThat(bench.player.hasCooldown(IRON_AXE)).isFalse();
  }

  @Test
  void aDeniedClockUseOnADeniedBlockDoesNotRewind() {
    bench.ability("chronos", "axes", AbilitySlot.FIRST, 1);
    bench.upgrade("axes", Worldsplitter.class, 1);
    throwAndLand(10.5D);

    rewindOnDeniedBlock(UseResult.DENY);

    assertThat(bench.player.hasCooldown(IRON_AXE)).isTrue();
  }

  private void throwAndLand(double x) {
    bench.player.holding(FakeItem.tool(IRON_AXE, 250));
    clicks.click(InteractAction.LEFT_CLICK_AIR);
    ProjectileRef ball = null;
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef projectile && bench.player.uuid().equals(projectile.shooterId())) {
        ball = projectile;
      }
    }
    assertThat(ball).isNotNull();
    ((FakeEntity) ball).moveTo(new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    bench.adapt.post(new ProjectileHitEvent(ball, null, bench.world.blockAt((int) x, SignatureBench.Y - 1, 0), null));
    bench.advance(40);
  }

  private PlayerInteractEvent rewind() {
    bench.player.holding(new FakeItem(RecallKitBench.CLOCK, 1));
    bench.player.setSneaking(true);
    return clicks.click(InteractAction.RIGHT_CLICK_AIR);
  }

  private PlayerInteractEvent rewindOnDeniedBlock(UseResult useItem) {
    bench.player.holding(new FakeItem(RecallKitBench.CLOCK, 1));
    bench.player.setSneaking(true);
    return bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, useItem));
  }
}
