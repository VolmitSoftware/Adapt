package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Stormshot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Ranged, first ability: frozen enemy arrows fly back at their shooters as your own. */
class ArrowStopTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private RecallKitBench clicks;
  private FakeLiving skeleton;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillRanged.class));
    clicks = new RecallKitBench(bench);
    skeleton = bench.world.add(new FakeLiving(Id.minecraft("skeleton"), new Loc(bench.world, 20.5D, SignatureBench.Y, 0.5D)));
    skeleton.trait(EntityTrait.ENEMY);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anEnemyArrowFreezesThenFliesBackAsYourShot() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("chronos", "ranged", AbilitySlot.FIRST, ArrowStop.class)).isNotNull();
    bench.upgrade("ranged", Stormshot.class, 2);
    FakeProjectile arrow = arrow(4.5D, skeleton);

    assertThat(freeze()).isTrue();
    assertThat(arrow.velocity().lengthSquared()).isZero();
    assertThat(arrow.hasGravity()).isFalse();
    bench.advance(25);

    assertThat(arrow.velocity().x()).isPositive();
    assertThat(arrow.hasGravity()).isTrue();
    assertThat(arrow.shooterId()).isEqualTo(bench.player.uuid());
    assertThat(arrow.pierceLevel()).isEqualTo(2);
  }

  @Test
  void yourOwnAndFarArrowsAreLeftFlying() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    FakeProjectile own = arrow(3.5D, bench.player);
    FakeProjectile far = arrow(9.5D, skeleton);

    assertThat(freeze()).isFalse();
    assertThat(own.velocity().lengthSquared()).isPositive();
    assertThat(far.velocity().lengthSquared()).isPositive();
  }

  @Test
  void theTopLevelReachesFarther() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 3);
    FakeProjectile far = arrow(9.5D, skeleton);

    assertThat(freeze()).isTrue();
    assertThat(far.velocity().lengthSquared()).isZero();
  }

  @Test
  void aShotSavedWhileFrozenFallsWhenItsChunkLoads() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    FakeProjectile arrow = arrow(4.5D, skeleton);
    assertThat(freeze()).isTrue();

    bench.adapt.post(new ChunkEntitiesEvent(bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.LOAD, List.of(arrow)));

    assertThat(arrow.hasGravity()).isTrue();
    assertThat(arrow.isPersistent()).isTrue();
  }

  @Test
  void frozenShotsResumeAtOnceWhenThePluginStops() {
    bench.ability("chronos", "ranged", AbilitySlot.FIRST, 1);
    ArrowStop stop = bench.handler("chronos", "ranged", AbilitySlot.FIRST, ArrowStop.class);
    FakeProjectile arrow = arrow(4.5D, skeleton);
    assertThat(freeze()).isTrue();

    bench.platform.scheduler().setRejectEntityTasks(true);
    stop.unregister();

    assertThat(arrow.hasGravity()).isTrue();
    assertThat(arrow.velocity().x()).isNegative();
  }

  private FakeProjectile arrow(double x, EntityRef shooter) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, x, SignatureBench.Y + 1D, 0.5D)));
    arrow.setShooter(shooter);
    arrow.setGravity(true);
    arrow.setVelocity(new Vec3(-1.5D, 0D, 0D));
    return arrow;
  }

  private boolean freeze() {
    bench.player.holding(new FakeItem(RecallKitBench.CLOCK, 1));
    bench.player.setSneaking(true);
    return clicks.click(InteractAction.RIGHT_CLICK_AIR).useItem() == UseResult.DENY;
  }
}
