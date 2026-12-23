package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Where bindings reach the server, Perfect Guard has no key: the right click that raises the shield opens the parry. */
class BlockingGuardRaiseTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    FakeBindings.install();
    bench = new SignatureBench(data, List.of(SkillBlocking.class));
    bench.profile.getData().getSkillLine("blocking")
        .setAdaptation(bench.registry.getAdaptation(BlockingPerfectGuard.ID), 5);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  @AfterEach
  void stop() {
    bench.close();
    FakeBindings.uninstall();
  }

  @Test
  void aRightClickWithTheShieldParries() {
    ItemRef shield = bench.player.inventory().offHand();
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND, shield,
        null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(hit().isCancelled()).isTrue();
  }

  /** Paper reports a raise in front of a mob as a click on the block behind it, with the block use denied. */
  @Test
  void aRaiseInFrontOfAMobParriesToo() {
    bench.world.set(0, 60, 3, "stone");
    ItemRef shield = bench.player.inventory().offHand();
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.OFF_HAND, shield,
        bench.world.blockAt(0, 60, 3), BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(hit().isCancelled()).isTrue();
  }

  @Test
  void noRaiseNoParry() {
    assertThat(hit().isCancelled()).isFalse();
  }

  @Test
  void aHitJustAfterTheShieldComesUpIsStillAPerfectGuard() throws InterruptedException {
    bench.profile.getData().getSkillLine("blocking")
        .setAdaptation(bench.registry.getAdaptation(BlockingPerfectGuard.ID), 1);
    FakeLiving husk = husk();
    raise();
    Thread.sleep(350L);

    assertThat(hit(husk).isCancelled()).isTrue();
    bench.platform.scheduler().advance(2);
    assertThat(husk.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void aShieldHeldPastTheWindowBlocksWithoutTheGuard() throws InterruptedException {
    BlockingPerfectGuard guard = (BlockingPerfectGuard) bench.registry.getAdaptation(BlockingPerfectGuard.ID);
    FakeLiving husk = husk();
    raise();
    Thread.sleep(guard.getWindowMillis(5) + GuardRaise.slack() + 60L);

    assertThat(hit(husk).isCancelled()).isFalse();
    bench.platform.scheduler().advance(2);
    assertThat(husk.hasEffect(Id.minecraft("slowness"))).isFalse();
  }

  @Test
  void aPlainWatcherSeesASlatePlateAndGlassFaceOnTheShield() {
    bench.platform.player("Watcher", 0.5D, 61D, 4.5D);
    raise();
    hit(husk());

    List<Id> shown = bench.world.blockDisplays().stream().map((FakeWorld.DisplayRequest request) -> request.block().type()).toList();
    assertThat(shown).contains(Id.minecraft("polished_deepslate"), Id.minecraft("light_blue_stained_glass"));
  }

  private void raise() {
    ItemRef shield = bench.player.inventory().offHand();
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND, shield,
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private FakeLiving husk() {
    return MutationKit.zombie(bench.world, 0.5D, 61D, 2.5D);
  }

  private EntityDamageByEntityEvent hit() {
    return hit(husk());
  }

  private EntityDamageByEntityEvent hit(FakeLiving husk) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, husk, husk, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
