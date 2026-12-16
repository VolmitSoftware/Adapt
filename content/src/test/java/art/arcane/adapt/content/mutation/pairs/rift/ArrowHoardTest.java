package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Blocking, third ability: Arrow Hoard pulls blocked arrows and tridents into the ender chest. */
class ArrowHoardTest {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id TRIDENT = Id.minecraft("trident");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillBlocking.class));
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.setBlocking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBlockedArrowRestingNearbyGoesToTheEnderChest() {
    bench.ability("rift", "blocking", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "blocking", AbilitySlot.THIRD, ArrowHoard.class)).isNotNull();
    FakeProjectile arrow = shot(ARROW, 3D);

    block(arrow);
    bench.advance(10);

    assertThat(bench.player.enderChest().contains(ARROW, 1)).isTrue();
    assertThat(arrow.isValid()).isFalse();
  }

  @Test
  void anArrowThatBouncesOutOfReachIsLeft() {
    bench.ability("rift", "blocking", AbilitySlot.THIRD, 1);
    FakeProjectile arrow = shot(ARROW, 6D);

    block(arrow);
    bench.advance(10);

    assertThat(bench.player.enderChest().contains(ARROW, 1)).isFalse();
    assertThat(arrow.isValid()).isTrue();
  }

  @Test
  void tridentsAreLeftBelowTheTopLevel() {
    bench.ability("rift", "blocking", AbilitySlot.THIRD, 2);
    FakeProjectile trident = shot(TRIDENT, 2D);

    block(trident);
    bench.advance(10);

    assertThat(bench.player.enderChest().contains(TRIDENT, 1)).isFalse();
  }

  @Test
  void theTopLevelPullsTridentsFromFurtherAway() {
    bench.ability("rift", "blocking", AbilitySlot.THIRD, 3);
    FakeProjectile trident = shot(TRIDENT, 7D);

    block(trident);
    bench.advance(10);

    assertThat(bench.player.enderChest().contains(TRIDENT, 1)).isTrue();
  }

  @Test
  void anotherPlayersTridentIsLeftForItsThrower() {
    bench.ability("rift", "blocking", AbilitySlot.THIRD, 3);
    FakeProjectile trident = shot(TRIDENT, 2D);
    trident.setShooter(bench.platform.player("Thrower", 6.5D, SignatureBench.Y, 0.5D));

    block(trident);
    bench.advance(10);

    assertThat(bench.player.enderChest().contains(TRIDENT, 1)).isFalse();
    assertThat(trident.isValid()).isTrue();
  }

  @Test
  void yourOwnTridentIsStillTaken() {
    bench.ability("rift", "blocking", AbilitySlot.THIRD, 3);
    FakeProjectile trident = shot(TRIDENT, 2D);
    trident.setShooter(bench.player);

    block(trident);
    bench.advance(10);

    assertThat(bench.player.enderChest().contains(TRIDENT, 1)).isTrue();
  }

  @Test
  void aClaimDuringTheDelayLeavesNoArrowForTheStash() {
    bench.ability("rift", "blocking", AbilitySlot.THIRD, 3);
    FakeProjectile arrow = shot(ARROW, 1D);

    block(arrow);
    arrow.setPickupRule(ArrowPickup.DISALLOWED);
    bench.advance(10);

    assertThat(bench.player.enderChest().contains(ARROW, 1)).isFalse();
    assertThat(arrow.isValid()).isTrue();
  }

  @Test
  void anArrowNobodyMayPickUpIsNeverTaken() {
    bench.ability("rift", "blocking", AbilitySlot.THIRD, 3);
    FakeProjectile arrow = shot(ARROW, 1D);
    arrow.setPickupRule(ArrowPickup.DISALLOWED);

    block(arrow);
    bench.advance(10);

    assertThat(bench.player.enderChest().contains(ARROW, 1)).isFalse();
  }

  @Test
  void anArrowThatWasNotBlockedStaysOut() {
    bench.ability("rift", "blocking", AbilitySlot.THIRD, 3);
    bench.player.setBlocking(false);
    FakeProjectile arrow = shot(ARROW, 1D);

    block(arrow);
    bench.advance(10);

    assertThat(bench.player.enderChest().contains(ARROW, 1)).isFalse();
  }

  private FakeProjectile shot(Id type, double distance) {
    return bench.world.add(new FakeProjectile(type, new Loc(bench.world, 0.5D + distance, SignatureBench.Y, 0.5D)));
  }

  private void block(FakeProjectile projectile) {
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, projectile, projectile, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, (double base) -> base));
  }
}
