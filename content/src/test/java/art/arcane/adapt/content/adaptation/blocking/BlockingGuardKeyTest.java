package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Perfect Guard on a key of its own parries from the first press, with no right-click needed to wake it. */
class BlockingGuardKeyTest {
  @TempDir
  Path data;

  private FakeBindings keys;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    keys = FakeBindings.install();
    keys.rebind(BlockingDeclarations.GUARD);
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
  void theGuardKeyParriesWithoutAnyRightClickFirst() {
    keys.press(bench.player, BlockingDeclarations.GUARD);
    bench.advance(1);

    assertThat(hit().isCancelled()).isTrue();
  }

  @Test
  void aRightClickNoLongerRaisesOnceTheGuardHasItsOwnKey() {
    ItemRef shield = bench.player.inventory().offHand();
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND, shield,
        null, null, null, null, null));

    assertThat(hit().isCancelled()).isFalse();
  }

  private EntityDamageByEntityEvent hit() {
    FakeLiving husk = MutationKit.zombie(bench.world, 0.5D, 61D, 2.5D);
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, husk, husk, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
