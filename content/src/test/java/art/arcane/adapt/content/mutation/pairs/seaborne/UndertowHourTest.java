package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Seaborne leading Chronos, third ability: Undertow Hour dashes out of a fight and leaves a slow, frozen-arrow field. */
class UndertowHourTest {
  @TempDir
  Path data;

  private SeaBench sea;
  private UndertowHour ability;
  private Maelstrom maelstrom;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  private void learn(int level) {
    ability = sea.ability(AbilitySlot.THIRD, level, UndertowHour.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    maelstrom = Maelstrom.instance();
    sea.bench.player.teleport(sea.bench.player.location().withRotation(-90F, 0F), TeleportCause.PLUGIN);
  }

  private void doubleTap() {
    sea.bench.adapt.post(new PlayerToggleSneakEvent(sea.bench.player, true));
    sea.bench.adapt.post(new PlayerToggleSneakEvent(sea.bench.player, false));
    sea.bench.adapt.post(new PlayerToggleSneakEvent(sea.bench.player, true));
  }

  private void pulse() {
    for (int tick = 0; tick < 25; tick++) {
      ability.onTick();
      sea.bench.advance(1);
    }
  }

  @Test
  void aDoubleTapOnLandDashesAlongTheLookAndSpendsTwoCharges() {
    learn(1);
    int full = maelstrom.charges(sea.bench.player);

    doubleTap();

    assertThat(sea.bench.player.velocity().x()).isGreaterThan(0.5D);
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(full - 2);
  }

  @Test
  void aSingleTapDoesNothing() {
    learn(1);
    int full = maelstrom.charges(sea.bench.player);

    sea.bench.adapt.post(new PlayerToggleSneakEvent(sea.bench.player, true));

    assertThat(sea.bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(full);
  }

  @Test
  void withoutTwoChargesTheDashIsRefusedAndTheChargesStay() {
    learn(1);
    assertThat(SeaborneKit.spendJet(sea.bench.player, maelstrom.charges(sea.bench.player) - 1)).isTrue();

    doubleTap();

    assertThat(sea.bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(1);
  }

  @Test
  void aJetInWaterLeavesTheFieldForTheOneChargeTheJetCosts() {
    learn(1);
    FakeProjectile arrow = arrowNear();
    int full = maelstrom.charges(sea.bench.player);

    sea.jet();
    pulse();

    assertThat(arrow.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(full - 1);
  }

  @Test
  void projectilesInTheFieldHangUntilItEnds() throws InterruptedException {
    learn(1);
    ability.getConfig().durationTicksByLevel = new int[]{8, 8, 8};
    FakeProjectile arrow = arrowNear();

    doubleTap();
    pulse();
    boolean hung = arrow.velocity().equals(Vec3.ZERO) && !arrow.hasGravity();
    for (int tick = 0; tick < 40 && !arrow.hasGravity(); tick++) {
      Thread.sleep(50L);
      ability.onTick();
      sea.bench.advance(1);
    }

    assertThat(hung).isTrue();
    assertThat(arrow.hasGravity()).isTrue();
  }

  @Test
  void creaturesInTheFieldSlowToAQuarterAndThePlayerIsNot() {
    learn(1);
    SeaMob zombie = sea.monster(2D);

    doubleTap();
    pulse();

    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0.25D, within(1.0E-9D));
    assertThat(sea.bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(1D);
  }

  @Test
  void enemyPlayersInTheFieldGetSlownessNotAHold() {
    learn(1);
    FakePlayer rival = sea.bench.platform.player("Rival", 2.5D, SignatureBench.Y, 0.5D);
    sea.bench.world.add(rival);

    doubleTap();
    pulse();

    assertThat(rival.effect(Id.minecraft("slowness"))).isNotNull();
    assertThat(rival.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(2);
  }

  @Test
  void theCooldownBlocksASecondField() {
    learn(1);
    doubleTap();
    sea.bench.player.setVelocity(Vec3.ZERO);
    int left = maelstrom.charges(sea.bench.player);

    doubleTap();

    assertThat(sea.bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(left);
  }

  @Test
  void theCooldownShortensWithLevel() {
    learn(3);
    assertThat(ability.cooldownMillis(1)).isEqualTo(15_000L);
    assertThat(ability.cooldownMillis(3)).isEqualTo(10_000L);
  }

  @Test
  void aHigherLevelDashesFartherAndWidensTheField() {
    learn(1);
    doubleTap();
    double first = sea.bench.player.velocity().x();
    stop();
    start();
    learn(3);
    doubleTap();

    assertThat(sea.bench.player.velocity().x()).isGreaterThan(first);
    assertThat(UndertowHour.byLevel(new UndertowHour.Config().radiusByLevel, 3)).isEqualTo(10D);
  }

  @Test
  void withoutTheAbilityADoubleTapDoesNothing() {
    sea.mutateOnly();
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);

    doubleTap();

    assertThat(sea.bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void theFieldIsDrawnWhereTheDashBegan() {
    learn(2);

    try (SeaborneCueSpy spy = new SeaborneCueSpy()) {
      Loc origin = sea.bench.player.location();
      doubleTap();

      SeaborneCueSpy.Sent drawn = spy.named("undertow_hour").getFirst();
      assertThat(drawn.args().number("radius", 0D)).isEqualTo(8D);
      assertThat(drawn.args().integer("ticks", 0)).isEqualTo(80);
      assertThat(drawn.at().position().x()).isEqualTo(origin.position().x());
    }
  }

  private FakeProjectile arrowNear() {
    FakeProjectile arrow = sea.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(sea.bench.world, 2.5D, SignatureBench.Y + 1D, 0.5D)));
    arrow.setVelocity(new Vec3(-1.5D, 0D, 0D));
    return arrow;
  }
}
