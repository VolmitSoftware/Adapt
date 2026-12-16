package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.ranged.RangedArrowRecovery;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Chronos, second ability: Unspent Quiver refunds the arrows of a rewound window. */
class UnspentQuiverTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() throws ReflectiveOperationException {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillChronos.class));
    archery = new Archery(bench);
    archery.recoveryChance(0D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRewindReturnsHalfTheArrowsOfTheRewoundWindowAtTheFirstLevel() {
    bench.ability("ranged", "chronos", AbilitySlot.SECOND, 1);
    bench.upgrade("chronos", SecondChance.class, 1);
    spent();
    bench.advance(220);
    for (int i = 0; i < 4; i++) {
      spent();
    }

    rewind();

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(2);
  }

  @Test
  void theTopLevelReturnsEveryArrow() {
    bench.ability("ranged", "chronos", AbilitySlot.SECOND, 3);
    bench.upgrade("chronos", SecondChance.class, 1);
    spent();
    spent();
    spent();

    rewind();

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(3);
  }

  @Test
  void arrowsStillLyingInTheWorldAreNotRefunded() {
    bench.ability("ranged", "chronos", AbilitySlot.SECOND, 3);
    bench.upgrade("chronos", SecondChance.class, 1);
    archery.loose();
    archery.loose();
    spent();

    rewind();

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(1);
  }

  @Test
  void aPluginTeleportThatIsNoRewindReturnsNothing() {
    bench.ability("ranged", "chronos", AbilitySlot.SECOND, 3);
    bench.upgrade("chronos", SecondChance.class, 1);
    spent();
    spent();

    teleport();

    assertThat(bench.count(ArrowShots.ARROW)).isZero();
  }

  @Test
  void withoutSecondChanceNothingReturns() {
    bench.ability("ranged", "chronos", AbilitySlot.SECOND, 3);
    spent();
    spent();

    rewind();

    assertThat(bench.count(ArrowShots.ARROW)).isZero();
  }

  @Test
  void pickedUpUnloadedReturnedAndUnconfirmedShotsStayOutOfTheRefund() {
    bench.ability("ranged", "chronos", AbilitySlot.SECOND, 3);
    bench.upgrade("chronos", SecondChance.class, 1);
    remove(archery.loose(), EntityRemoveEvent.Cause.PICKUP);
    remove(archery.loose(), EntityRemoveEvent.Cause.UNLOAD);
    remove(archery.loose(), EntityRemoveEvent.Cause.DISCARD);
    remove(archery.loose(), EntityRemoveEvent.Cause.CHANGED_DIMENSION);
    FakeProjectile returned = archery.loose();
    archery.hit(returned, MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 6.5D), 3D);
    returned.setPickupRule(ArrowPickup.DISALLOWED);
    remove(returned, EntityRemoveEvent.Cause.DISCARD);
    FakeProjectile piercing = archery.loose();
    piercing.setPierceLevel(1);
    archery.hit(piercing, MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 7.5D), 3D);
    remove(piercing, EntityRemoveEvent.Cause.DISCARD);

    rewind();

    assertThat(bench.count(ArrowShots.ARROW)).isZero();
  }

  @Test
  void evenAnOversizedMultiplierCannotReturnMoreThanThePaidLosses() {
    bench.ability("ranged", "chronos", AbilitySlot.SECOND, 3);
    bench.upgrade("chronos", SecondChance.class, 1);
    bench.handler("ranged", "chronos", AbilitySlot.SECOND, UnspentQuiver.class)
        .getConfig().refundByLevel = new double[]{2D, 2D, 2D};
    spent();
    remove(archery.loose(), EntityRemoveEvent.Cause.DEATH);

    rewind();

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(2);
  }

  @Test
  void aPaidShotReturnsOnceWhetherOrNotRecoveryWins() throws ReflectiveOperationException {
    bench.ability("ranged", "chronos", AbilitySlot.SECOND, 3);
    bench.upgrade("chronos", SecondChance.class, 1);
    archery.learn("ranged", RangedArrowRecovery.ID, RangedArrowRecovery.class, 1);
    archery.recoveryChance(100D);
    spent();
    archery.recoveryChance(0D);
    spent();
    bench.advance(2);
    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(1);

    rewind();

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(2);
  }

  private void spent() {
    FakeProjectile arrow = archery.loose();
    archery.hit(arrow, MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 6.5D), 3D);
    remove(arrow, EntityRemoveEvent.Cause.DISCARD);
  }

  private void remove(FakeProjectile arrow, EntityRemoveEvent.Cause cause) {
    arrow.remove();
    bench.adapt.post(new EntityRemoveEvent(arrow, cause));
  }

  private void rewind() {
    var origin = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, origin, origin));
    bench.player.moveTo(origin.add(5D, 0D, 0D));
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.MAGIC, Id.minecraft("magic"), 500D,
        FinalDamage.IDENTITY));
    bench.advance(2);
  }

  private void teleport() {
    bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), bench.player.location().add(5D, 0D, 0D),
        TeleportCause.PLUGIN));
  }
}
