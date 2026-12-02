package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Chronos, first ability: Wall Stasis stops shots near a latched player. */
class WallStasisTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void latchingStopsANearbyArrowUntilYouLetGo() {
    learn(1);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.location().add(0D, 1D, 2D)));
    arrow.setVelocity(new Vec3(0D, 0D, -1D));

    latch();
    assertThat(arrow.velocity()).isEqualTo(Vec3.ZERO);
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
    bench.advance(1);

    assertThat(arrow.velocity()).isEqualTo(new Vec3(0D, 0D, -1D));
  }

  @Test
  void anArrowOutOfReachFliesOn() {
    learn(1);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.location().add(0D, 1D, 8D)));
    arrow.setVelocity(new Vec3(0D, 0D, -1D));

    latch();

    assertThat(arrow.velocity()).isEqualTo(new Vec3(0D, 0D, -1D));
  }

  @Test
  void heldArrowsFlyOnWhenThePlayerLeaves() {
    learn(1);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.location().add(0D, 1D, 2D)));
    arrow.setVelocity(new Vec3(0D, 0D, -1D));
    latch();

    bench.adapt.post(new PlayerQuitEvent(bench.player));

    assertThat(arrow.hasGravity()).isTrue();
    assertThat(arrow.velocity()).isEqualTo(new Vec3(0D, 0D, -1D));
  }

  @Test
  void heldArrowsFlyOnWhenThePlayersTasksRetire() {
    learn(1);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.location().add(0D, 1D, 2D)));
    arrow.setVelocity(new Vec3(0D, 0D, -1D));
    latch();

    bench.platform.scheduler().setRejectEntityTasks(true);
    bench.advance(2);
    bench.platform.scheduler().setRejectEntityTasks(false);

    assertThat(arrow.hasGravity()).isTrue();
  }

  @Test
  void aHeldArrowSavedMidHoldGetsItsGravityBackWhenItLoads() {
    learn(1);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.location().add(0D, 1D, 2D)));
    arrow.setVelocity(new Vec3(0D, 0D, -1D));
    latch();

    TemporalFreezeRegistry.thaw(new ChunkEntitiesEvent(bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.LOAD,
        List.<EntityRef>of(arrow)));

    assertThat(arrow.hasGravity()).isTrue();
  }

  private void latch() {
    bench.world.set(1, SignatureBench.Y, 0, "stone");
    AgilityParents.sprintJump(bench);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    assertThat(AgilityMoves.latched(bench.player)).isTrue();
  }

  private void learn(int level) {
    bench.ability("agility", "chronos", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
