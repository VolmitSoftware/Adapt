package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Chronos, second ability: Stopped Volley holds the arrows loosed during a stop and lets them go together. */
class StoppedVolleyTest {
  private static final Vec3 LINE = new Vec3(0D, 0D, 1D);

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillChronos.class));
    archery = new Archery(bench);
    bench.player.setHandRaised(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void arrowsLoosedDuringTheStopHangFrozenABlockAhead() {
    learn(1);
    PlayerSwapHandItemsEvent press = press();

    FakeProjectile arrow = shoot();
    bench.advance(2);

    assertThat(press.isCancelled()).isTrue();
    assertThat(arrow.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(arrow.hasGravity()).isFalse();
    assertThat(arrow.location().z()).isCloseTo(bench.player.eyeLocation().z() + 1D, within(0.001D));
  }

  @Test
  void theKeyAgainReleasesEveryArrowAtFullSpeedWithTheDamageBonus() {
    learn(1);
    press();
    FakeProjectile first = shoot();
    FakeProjectile second = shoot();
    bench.advance(2);
    bench.player.setHandRaised(false);

    press();

    for (FakeProjectile arrow : List.of(first, second)) {
      assertThat(arrow.velocity().z()).isCloseTo(Archery.FULL_DRAW_SPEED, within(0.001D));
      assertThat(arrow.hasGravity()).isTrue();
      assertThat(arrow.damage()).isCloseTo(2.4D, within(0.001D));
    }
  }

  @Test
  void theStopLetsGoByItselfAfterSixSeconds() {
    learn(1);
    press();
    FakeProjectile arrow = shoot();
    bench.advance(100);
    assertThat(arrow.velocity()).isEqualTo(Vec3.ZERO);

    bench.advance(25);

    assertThat(arrow.velocity().z()).isCloseTo(Archery.FULL_DRAW_SPEED, within(0.001D));
  }

  @Test
  void theCapPerLevelHoldsTheRestFlyNormally() {
    learn(1);
    press();
    List<FakeProjectile> volley = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      volley.add(shoot());
    }
    bench.advance(2);

    assertThat(volley.stream().filter((FakeProjectile arrow) -> arrow.velocity().equals(Vec3.ZERO)).count()).isEqualTo(3);

  }

  @Test
  void loggingOutReleasesTheArrowsAsLiveShotsKeepingTheirPickupRule() {
    learn(1);
    press();
    FakeProjectile plain = shoot();
    FakeProjectile infinity = archery.loose();
    infinity.setPickupRule(ArrowPickup.DISALLOWED);
    bench.advance(2);

    bench.adapt.post(new PlayerQuitEvent(bench.player));

    assertThat(plain.velocity().z()).isCloseTo(Archery.FULL_DRAW_SPEED, within(0.001D));
    assertThat(plain.pickupRule()).isEqualTo(ArrowPickup.ALLOWED);
    assertThat(infinity.velocity().z()).isCloseTo(Archery.FULL_DRAW_SPEED, within(0.001D));
    assertThat(infinity.pickupRule()).isEqualTo(ArrowPickup.DISALLOWED);
    assertThat(plain.damage()).isCloseTo(2D, within(0.001D));
  }

  @Test
  void anUnloadingChunkReleasesTheArrowsInIt() {
    learn(1);
    press();
    FakeProjectile arrow = shoot();
    bench.advance(2);

    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(arrow.location().chunkX(), arrow.location().chunkZ()),
        ChunkEvent.Phase.UNLOAD, false));

    assertThat(arrow.velocity().z()).isCloseTo(Archery.FULL_DRAW_SPEED, within(0.001D));
  }

  @Test
  void heldShotsDoNotEchoWhenLoosedAndTheReleaseMakesOneEcho() {
    learn(1);
    bench.kit.learn("ranged", "chronos", AbilitySlot.FIRST, 1);
    press();
    shoot();
    shoot();
    shoot();
    bench.advance(40);
    assertThat(echoes()).describedAs(echoes().stream().map((ProjectileRef echo) -> echo.type() + " " + echo.location() + " "
        + echo.velocity() + " " + echo.pickupRule()).toList().toString()).isEmpty();
    bench.player.setHandRaised(false);

    press();
    bench.advance(14);

    assertThat(echoes()).hasSize(1);
    assertThat(echoes().get(0).pickupRule()).isEqualTo(ArrowPickup.DISALLOWED);
  }

  @Test
  void aSecondStopWaitsForTheCooldown() {
    StoppedVolley volley = learn(1);
    press();
    press();
    assertThat(bench.ready(volley)).isFalse();

    bench.player.setHandRaised(true);
    press();
    FakeProjectile arrow = shoot();
    bench.advance(2);

    assertThat(arrow.velocity().z()).isCloseTo(Archery.FULL_DRAW_SPEED, within(0.001D));
  }

  @Test
  void aTopLevelStopHoldsFiveArrowsForAFortyPercentBonus() {
    learn(3);
    press();
    List<FakeProjectile> volley = new ArrayList<>();
    for (int i = 0; i < 6; i++) {
      volley.add(shoot());
    }
    bench.advance(2);
    assertThat(volley.stream().filter((FakeProjectile arrow) -> arrow.velocity().equals(Vec3.ZERO)).count()).isEqualTo(5);

    bench.player.setHandRaised(false);
    press();

    assertThat(volley.get(0).damage()).isCloseTo(2.8D, within(0.001D));
  }

  private StoppedVolley learn(int level) {
    bench.ability("ranged", "chronos", AbilitySlot.SECOND, level);
    return bench.handler("ranged", "chronos", AbilitySlot.SECOND, StoppedVolley.class);
  }

  private FakeProjectile shoot() {
    return archery.loose(1F, LINE);
  }

  private PlayerSwapHandItemsEvent press() {
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().offHand(),
        bench.player.inventory().mainHand()));
  }

  private List<ProjectileRef> echoes() {
    return bench.world.entities().stream()
        .filter((EntityRef entity) -> entity instanceof ProjectileRef projectile && RangedProjectiles.isCopy(projectile))
        .map(ProjectileRef.class::cast).toList();
  }
}
