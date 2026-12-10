package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingPerfectGuard;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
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

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Blocking, first ability: Tuned Shield widens Perfect Guard for Masterwork shields. */
class TunedShieldTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillBlocking.class, "blocking");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void masterworkPointsBuyParryTicksUpToTheCap() {
    TunedShield shield = craft.ability(AbilitySlot.FIRST, 1, TunedShield.class);
    ItemRef tuned = Forging.mark(FakeItem.tool("shield", 336), 120);

    assertThat(shield.extraTicks(tuned, 1)).isEqualTo(2);
    assertThat(shield.extraTicks(tuned, 3)).isEqualTo(4);
    assertThat(shield.extraTicks(Forging.mark(FakeItem.tool("shield", 336), 1000), 3)).isEqualTo(8);
    assertThat(shield.extraTicks(FakeItem.tool("shield", 336), 3)).isZero();
  }

  @Test
  void aHitJustPastPerfectGuardsWindowIsStillParried() throws InterruptedException {
    craft.ability(AbilitySlot.FIRST, 3, TunedShield.class);
    craft.learn("blocking", "blocking/perfect_guard", 1, BlockingPerfectGuard.class);

    assertThat(lateHit(Forging.mark(FakeItem.tool("shield", 336), 200)).isCancelled()).isTrue();
  }

  @Test
  void withoutPerfectGuardThereIsNoWindowToWiden() throws InterruptedException {
    craft.ability(AbilitySlot.FIRST, 3, TunedShield.class);

    assertThat(lateHit(Forging.mark(FakeItem.tool("shield", 336), 200)).isCancelled()).isFalse();
  }

  private EntityDamageByEntityEvent lateHit(ItemRef shield) throws InterruptedException {
    craft.bench.player.inventory().setOffHand(shield);
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND,
        shield, null, null, null, UseResult.DENY, UseResult.DEFAULT));
    BlockingPerfectGuard guard = (BlockingPerfectGuard) craft.bench.registry.getAdaptation(BlockingPerfectGuard.ID);
    int level = Parents.level(craft.bench.player, BlockingPerfectGuard.ID);
    Thread.sleep((level > 0 ? guard.getWindowMillis(level) : 0L) + 60L);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2.5D);
    return craft.bench.adapt.post(new EntityDamageByEntityEvent(craft.bench.player, zombie, zombie,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 4D, false,
        FinalDamage.IDENTITY));
  }
}
