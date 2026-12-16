package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Ranged, first ability: Quiver Rift gathers your arrows and draws from your ender chest. */
class QuiverRiftTest {
  private static final Id ARROW = Id.minecraft("arrow");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakingPullsYourStuckAndDroppedArrowsIntoTheInventory() {
    QuiverRift quiver = learn(1);
    FakeProjectile stuck = stuckArrow(3.5D);
    bench.world.dropItem(new Vec3(2.5D, SignatureBench.Y, 0.5D), arrows(3));

    pulse(quiver);

    assertThat(stuck.isValid()).isFalse();
    assertThat(stuck.pickupRule()).isEqualTo(ArrowPickup.DISALLOWED);
    assertThat(bench.player.inventory().contains(ARROW, 4)).isTrue();
    assertThat(bench.world.items()).noneMatch(FakeItemEntity::isValid);
  }

  @Test
  void aFullInventoryLeavesTheShotCollectible() {
    QuiverRift quiver = learn(1);
    FakeProjectile stuck = stuckArrow(3.5D);
    for (int slot = 0; slot < 36; slot++) {
      bench.player.inventory().setItem(slot, FakeItem.of("stone"));
    }

    pulse(quiver);

    assertThat(stuck.isValid()).isTrue();
    assertThat(stuck.pickupRule()).isEqualTo(ArrowPickup.ALLOWED);
  }

  @Test
  void theTopLevelReachesArrowsTheFirstLevelLeaves() {
    QuiverRift quiver = learn(1);
    FakeProjectile far = stuckArrow(9.5D);

    pulse(quiver);
    assertThat(far.isValid()).isTrue();

    bench.kit.learn("rift", "ranged", AbilitySlot.FIRST, 3);
    pulse(quiver);
    assertThat(far.isValid()).isFalse();
  }

  @Test
  void withoutAVoidMagnetSneakingLeavesTheArrows() {
    bench.ability("rift", "ranged", AbilitySlot.FIRST, 3);
    QuiverRift quiver = bench.handler("rift", "ranged", AbilitySlot.FIRST, QuiverRift.class);
    FakeProjectile stuck = stuckArrow(3.5D);

    pulse(quiver);

    assertThat(stuck.isValid()).isTrue();
  }

  @Test
  void someoneElsesArrowStaysWhereItIs() {
    QuiverRift quiver = learn(3);
    FakeProjectile other = stuckArrow(3.5D);
    other.setShooter(null);

    pulse(quiver);

    assertThat(other.isValid()).isTrue();
  }

  @Test
  void drawingABowWithNoArrowsTakesThemFromTheEnderChest() {
    learn(1);
    bench.player.enderChest().addItem(arrows(40));
    bench.player.holding(FakeItem.of("bow"));

    draw();

    assertThat(bench.player.inventory().contains(ARROW, 16)).isTrue();
    assertThat(bench.player.enderChest().contains(ARROW, 24)).isTrue();
    assertThat(bench.player.enderChest().contains(ARROW, 25)).isFalse();
  }

  @Test
  void aBowWithArrowsAlreadyOnYouLeavesTheEnderChest() {
    learn(1);
    bench.player.enderChest().addItem(arrows(40));
    bench.player.holding(FakeItem.of("bow"));
    bench.player.inventory().setItem(5, arrows(2));

    draw();

    assertThat(bench.player.enderChest().contains(ARROW, 40)).isTrue();
  }

  @Test
  void aPlayerWhoHasNotLearnedItKeepsTheirArrowsWhereTheyLie() {
    bench.kit.mutate("rift", "ranged");
    QuiverRift quiver = bench.handler("rift", "ranged", AbilitySlot.FIRST, QuiverRift.class);
    FakeProjectile stuck = stuckArrow(3.5D);

    pulse(quiver);

    assertThat(stuck.isValid()).isTrue();
  }

  @Test
  void drawingOnABlockWhoseUseIsDeniedStillTakesArrowsFromTheEnderChest() {
    learn(1);
    bench.player.enderChest().addItem(arrows(40));
    bench.player.holding(FakeItem.of("bow"));

    bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DEFAULT));

    assertThat(bench.player.inventory().contains(ARROW, 16)).isTrue();
  }

  @Test
  void aDrawWhoseItemUseIsDeniedLeavesTheEnderChest() {
    learn(1);
    bench.player.enderChest().addItem(arrows(40));
    bench.player.holding(FakeItem.of("bow"));

    bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DENY));

    assertThat(bench.player.enderChest().contains(ARROW, 40)).isTrue();
  }

  private QuiverRift learn(int level) {
    bench.ability("rift", "ranged", AbilitySlot.FIRST, level);
    bench.upgrade("rift", PocketRealm.class, 1);
    return bench.handler("rift", "ranged", AbilitySlot.FIRST, QuiverRift.class);
  }

  private void pulse(QuiverRift quiver) {
    bench.player.setSneaking(true);
    quiver.onTick();
    bench.advance(2);
  }

  private void draw() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private FakeProjectile stuckArrow(double x) {
    FakeProjectile arrow = new FakeProjectile(ARROW, new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    arrow.setShooter(bench.player);
    arrow.setInBlock(true);
    arrow.setItem(FakeItem.of("arrow"));
    return bench.world.add(arrow);
  }

  private static FakeItem arrows(int amount) {
    FakeItem item = FakeItem.of("arrow");
    item.setAmount(amount);
    return item;
  }
}
