package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Agility, third ability: Skewer Slide carries a creature a spear slide runs into. */
class SkewerSlideTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "agility", SkillAgility.class);
    k.holdSpear();
    k.ground("stone");
    zombie = k.zombie(0.5D, 1.3D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aSpearSlideIntoACreatureSkewersItAndCarriesIt() {
    learn(1);
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      slide();
      move(0D, 0.5D);
      move(0D, 0.5D);
      k.bench.advance(1);

      List<KineticsCueSpy.Sent> cues = spy.named("skewer_slide");
      assertThat(cues).isNotEmpty();
      assertThat(cues.get(0).args().integer("phase", -1)).isEqualTo(SkewerSlide.Phase.SKEWER.ordinal());
      assertThat(zombie.velocity().z()).isCloseTo(0.5D, within(1.0E-9D));
    }
  }

  @Test
  void aCreatureASpearsLengthAheadIsCaught() {
    zombie.teleport(zombie.location().add(0D, 0D, 1.2D), TeleportCause.PLUGIN);
    learn(1);
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      slide();
      move(0D, 0.1D);
      k.bench.advance(1);

      assertThat(spy.named("skewer_slide")).isNotEmpty();
    }
  }

  @Test
  void aWallAtTheEndAddsTheBonusAndStunsIt() {
    learn(1);
    k.bench.world.set(0, Y, 2, "stone");
    k.bench.world.set(0, Y + 1, 2, "stone");
    double before = zombie.health();
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      slide();
      move(0D, 0.5D);
      zombie.teleport(new Loc(k.bench.world, 0.5D, Y, 1.5D), TeleportCause.PLUGIN);
      move(0D, 0.5D);
      k.bench.advance(1);

      List<KineticsCueSpy.Sent> cues = spy.named("skewer_slide");
      assertThat(cues.get(cues.size() - 1).args().integer("phase", -1)).isEqualTo(SkewerSlide.Phase.WALL.ordinal());
    }
    assertThat(before - zombie.health()).isGreaterThan(4D);
    assertThat(zombie.effect(SkewerSlide.SLOWNESS)).isNotNull();
    assertThat(zombie.effect(SkewerSlide.SLOWNESS).amplifier()).isEqualTo(4);
    assertThat(zombie.effect(SkewerSlide.SLOWNESS).durationTicks()).isEqualTo(10);
  }

  @Test
  void anOpenEndHitsWithoutTheWallBonusOrStun() {
    learn(1);
    double before = zombie.health();
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      slide();
      move(0D, 0.5D);
      zombie.teleport(new Loc(k.bench.world, 0.5D, Y, 7.5D), TeleportCause.PLUGIN);
      move(0D, 0.5D);
      k.bench.advance(1);

      List<KineticsCueSpy.Sent> cues = spy.named("skewer_slide");
      assertThat(cues.get(cues.size() - 1).args().integer("phase", -1)).isEqualTo(SkewerSlide.Phase.END.ordinal());
    }
    assertThat(zombie.health()).isLessThan(before);
    assertThat(zombie.effect(SkewerSlide.SLOWNESS)).isNull();
  }

  @Test
  void aHigherLevelCarriesFarther() {
    learn(3);
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      slide();
      move(0D, 0.5D);
      zombie.teleport(new Loc(k.bench.world, 0.5D, Y, 7.5D), TeleportCause.PLUGIN);
      move(0D, 0.5D);
      k.bench.advance(1);

      List<KineticsCueSpy.Sent> cues = spy.named("skewer_slide");
      assertThat(cues).hasSize(1);
      assertThat(zombie.velocity().z()).isCloseTo(0.5D, within(1.0E-9D));
    }
  }

  @Test
  void aPlayerIsStruckButNeverCarried() {
    learn(1);
    zombie.remove();
    FakePlayer rival = k.bench.platform.player("Rival", 0.5D, Y, 1.3D);
    double before = rival.health();

    slide();
    move(0D, 0.5D);
    k.bench.advance(1);
    assertThat(rival.health()).isLessThan(before);

    move(0D, 0.5D);
    k.bench.advance(1);
    assertThat(rival.velocity().z()).isNotCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void noSkewerWithoutASpear() {
    learn(1);
    k.holdMace();
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      slide();
      move(0D, 0.5D);
      move(0D, 0.5D);
      k.bench.advance(1);

      assertThat(spy.named("skewer_slide")).isEmpty();
    }
  }

  @Test
  void theCooldownHoldsTheNextSkewer() {
    SkewerSlide ability = learn(1);
    slide();
    move(0D, 0.5D);
    k.bench.advance(1);

    assertThat(k.bench.ready(ability)).isFalse();
  }

  private SkewerSlide learn(int level) {
    SkewerSlide ability = k.learn(AbilitySlot.THIRD, level, SkewerSlide.class);
    k.bench.upgrade("agility", Slipstream.class, 1);
    return ability;
  }

  private void slide() {
    k.bench.player.setSprinting(true);
    k.bench.player.setOnGround(true);
    Loc at = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at, at));
    k.bench.player.setSneaking(true);
    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, true));
  }

  private void move(double dx, double dz) {
    Loc at = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at.add(-dx, 0D, -dz), at));
  }
}
