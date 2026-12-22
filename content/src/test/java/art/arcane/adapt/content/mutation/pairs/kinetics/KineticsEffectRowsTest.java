package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;

/** The Kinetics pair cues of the effect pass: what each sends, where, and when it ends. */
class KineticsEffectRowsTest {
  private static final WorldRef WORLD = mock(WorldRef.class);

  @TempDir
  Path data;

  @Test
  void runningWoundAttachesOneCutAndEndsItWithTheBleed() {
    KineticsBench k = new KineticsBench(data, "swords", SkillSwords.class);
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      FakeLiving zombie = runningWoundHit(k);
      List<KineticsCueSpy.Sent> cuts = spy.named("running_wound_cut");

      assertThat(cuts).hasSize(1);
      assertThat(cuts.get(0).attach()).isNotNull();
      assertThat(cuts.get(0).entity()).isEqualTo(zombie);
      assertThat(cuts.get(0).args().number("side", 0D)).isIn(1D, -1D);
      assertThat(spy.named("running_wound")).isEmpty();
      assertThat(cuts.get(0).attach().ended()).isFalse();

      k.bench.advance(120);

      assertThat(cuts.get(0).attach().ended()).isTrue();
    } finally {
      k.close();
    }
  }

  @Test
  void runningWoundEndsTheCutWhenTheTargetDies() {
    KineticsBench k = new KineticsBench(data, "swords", SkillSwords.class);
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      FakeLiving zombie = runningWoundHit(k);
      zombie.setHealth(0D);

      k.bench.advance(21);

      assertThat(spy.named("running_wound_cut").get(0).attach().ended()).isTrue();
    } finally {
      k.close();
    }
  }

  @Test
  void runningWoundYawIsRelativeToTheBodyAndWraps() {
    assertThat(RunningWound.relativeYaw(10D, 350D)).isCloseTo(20D, within(1.0E-9D));
    assertThat(RunningWound.relativeYaw(-170D, 170D)).isCloseTo(20D, within(1.0E-9D));
    assertThat(RunningWound.relativeYaw(90D, 0D)).isCloseTo(90D, within(1.0E-9D));
  }

  @Test
  void runningWoundSideIsTheFlankFacingTheAttacker() {
    Loc body = new Loc(WORLD, 0D, 64D, 0D, 0F, 0F);
    assertThat(RunningWound.side(body, new Loc(WORLD, -2D, 64D, 0D))).isEqualTo(1D);
    assertThat(RunningWound.side(body, new Loc(WORLD, 2D, 64D, 0D))).isEqualTo(-1D);
  }

  @Test
  void lanceDrainSendsTheThreadOnTheDrainerNamingTheTarget() {
    KineticsBench k = new KineticsBench(data, "tragoul", SkillTragOul.class);
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      k.learn(AbilitySlot.SECOND, 1, LanceDrain.class);
      k.bench.upgrade("kinetics", Lancer.class, 1);
      k.holdSpear();
      k.bench.player.setHealth(10D);
      run(k);
      FakeLiving zombie = k.zombie(0.5D, 2.5D);

      k.bench.kit.hit(k.bench.player, zombie, 4D, false);
      List<KineticsCueSpy.Sent> threads = spy.named("lance_drain");

      assertThat(threads).hasSize(1);
      assertThat(threads.get(0).entity()).isEqualTo(k.bench.player);
      assertThat(threads.get(0).args().entity("target", (UUID) null)).isEqualTo(zombie.uuid());
      assertThat(threads.get(0).args().number("height", 0D)).isCloseTo(zombie.height(), within(1.0E-9D));
      assertThat(threads.get(0).args().has("dx")).isFalse();
    } finally {
      k.close();
    }
  }

  private static FakeLiving runningWoundHit(KineticsBench k) {
    k.learn(AbilitySlot.FIRST, 1, RunningWound.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.bench.upgrade("swords", Witherblade.class, 1);
    k.holdSpear();
    FakeLiving zombie = k.zombie(0.5D, 2.5D);
    run(k);
    k.bench.kit.hit(k.bench.player, zombie, 4D, false);
    return zombie;
  }

  private static void run(KineticsBench k) {
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.3D, 0D, 0D)));
  }
}
