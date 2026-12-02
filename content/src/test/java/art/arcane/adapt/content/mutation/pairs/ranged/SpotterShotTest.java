package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Trueflight;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.StandInBolts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Golemancy, first ability: Spotter Shot steers arrows at the mob your golem fights. */
class SpotterShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;
  private GolemFixture golems;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillGolemancy.class));
    archery = new Archery(bench);
    golems = new GolemFixture(bench);
    zombie = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 12.5D);
  }

  @AfterEach
  void stop() {
    golems.close();
    bench.close();
  }

  @Test
  void anArrowTurnsTowardTheMobTheGolemFights() {
    bench.ability("ranged", "golemancy", AbilitySlot.FIRST, 1);
    SpotterShot spotter = bench.handler("ranged", "golemancy", AbilitySlot.FIRST, SpotterShot.class);
    golems.golem(4.5D, 4.5D).setTarget(zombie);

    FakeProjectile arrow = archery.loose();
    spotter.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().x()).isGreaterThan(0D);
  }

  @Test
  void theFiredArrowItselfTurnsAndFacesItsFlight() {
    bench.ability("ranged", "golemancy", AbilitySlot.FIRST, 1);
    SpotterShot spotter = bench.handler("ranged", "golemancy", AbilitySlot.FIRST, SpotterShot.class);
    golems.golem(4.5D, 4.5D).setTarget(zombie);

    try (StandInBolts bolts = StandInBolts.install()) {
      FakeProjectile arrow = archery.loose();
      spotter.onTick();
      bench.advance(1);

      assertThat(bolts.requests()).isZero();
      assertThat(arrow.isValid()).isTrue();
      assertThat(arrow.velocity().x()).isGreaterThan(0D);
      Vec3 heading = arrow.velocity().normalize();
      assertThat((double) arrow.yaw()).isCloseTo(Math.toDegrees(Math.atan2(heading.x(), heading.z())), within(0.5D));
    }
  }

  @Test
  void theSteeredArrowCarriesTheSeekTrail() {
    bench.ability("ranged", "golemancy", AbilitySlot.FIRST, 1);
    SpotterShot spotter = bench.handler("ranged", "golemancy", AbilitySlot.FIRST, SpotterShot.class);
    golems.golem(4.5D, 4.5D).setTarget(zombie);
    List<AdaptEffectEvent> attached = new ArrayList<>();
    bench.adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.ATTACH && RangedFidelity.CUE_SEEK_TRAIL.equals(event.cue())) {
        attached.add(event);
      }
    });

    FakeProjectile arrow = archery.loose();
    arrow.setOnGround(false);
    spotter.onTick();
    bench.advance(1);
    spotter.onTick();
    bench.advance(1);

    assertThat(attached).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.entity()).isSameAs(arrow);
      assertThat(event.owner()).isSameAs(spotter);
    });
  }

  @Test
  void anArrowTrueflightFliesIsNotAlsoSteeredAtTheGolemsMob() {
    bench.ability("ranged", "golemancy", AbilitySlot.FIRST, 1);
    SpotterShot spotter = bench.handler("ranged", "golemancy", AbilitySlot.FIRST, SpotterShot.class);
    bench.upgrade("ranged", Trueflight.class, 1);
    golems.golem(4.5D, 4.5D).setTarget(zombie);
    MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));

    FakeProjectile arrow = archery.loose();
    spotter.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().x()).isZero();
  }

  @Test
  void arrowsPassThroughYourGolems() {
    bench.ability("ranged", "golemancy", AbilitySlot.FIRST, 1);
    RangedMob golem = golems.golem(0.5D, 4.5D);

    ProjectileHitEvent hit = bench.adapt.post(new ProjectileHitEvent(archery.loose(), golem, null, null));

    assertThat(hit.isCancelled()).isTrue();
  }

  @Test
  void anIdleGolemGuidesNothing() {
    bench.ability("ranged", "golemancy", AbilitySlot.FIRST, 3);
    SpotterShot spotter = bench.handler("ranged", "golemancy", AbilitySlot.FIRST, SpotterShot.class);
    golems.golem(4.5D, 4.5D);

    FakeProjectile arrow = archery.loose();
    spotter.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().x()).isZero();
  }
}
