package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Blocking, third ability: Splinter Guard shreds and staggers an attacker met by a timed block. */
class SplinterGuardTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id SWORD = Id.minecraft("iron_sword");

  @TempDir
  Path data;

  private AxesBench axes;
  private SunderingCleave cleave;
  private FakeLiving attacker;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillBlocking.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    axes.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    attacker = MutationKit.zombie(axes.bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aTimedBlockFullyShredsAndReelsTheAttacker() {
    learn(1);

    EntityDamageByEntityEvent hit = timedBlock(attacker);

    assertThat(hit.isCancelled() || hit.blockedDamage() > 0D).isTrue();
    assertThat(cleave.stacks(axes.bench.player, attacker)).isEqualTo(cleave.getMaxStacks(1));
    assertThat(attacker.effect(SLOWNESS).amplifier()).isEqualTo(3);
    assertThat(attacker.effect(SLOWNESS).durationTicks()).isEqualTo(40);
    assertThat(attacker.effect(WEAKNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void theTopLevelReelsLonger() {
    learn(3);

    timedBlock(attacker);

    assertThat(attacker.effect(SLOWNESS).durationTicks()).isEqualTo(60);
  }

  @Test
  void aLateBlockDoesNothing() throws InterruptedException {
    learn(3);
    raise();
    Thread.sleep(650L);

    struck(attacker);

    assertThat(cleave.stacks(axes.bench.player, attacker)).isZero();
    assertThat(attacker.effect(SLOWNESS)).isNull();
  }

  @Test
  void theSameAttackerSplintersOncePerInterval() {
    learn(3);
    timedBlock(attacker);
    attacker.removeEffect(SLOWNESS);

    timedBlock(attacker);

    assertThat(attacker.effect(SLOWNESS)).isNull();
  }

  @Test
  void aPlayerAttackerGetsAnItemCooldownNotSlowness() {
    learn(2);
    FakePlayer rival = axes.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    rival.holding(FakeItem.tool("iron_sword", 250));

    timedBlock(rival);

    assertThat(rival.cooldownTicks(SWORD)).isEqualTo(30);
    assertThat(rival.effect(SLOWNESS)).isNull();
  }

  @Test
  void aBossIsShreddedButDoesNotReel() {
    learn(3);
    attacker.trait(EntityTrait.BOSS);

    timedBlock(attacker);

    assertThat(cleave.stacks(axes.bench.player, attacker)).isEqualTo(cleave.getMaxStacks(1));
    assertThat(attacker.effect(SLOWNESS)).isNull();
  }

  @Test
  void withoutAnAxeTheTimedBlockDoesNothing() {
    learn(3);
    axes.bench.player.holding(FakeItem.tool("iron_sword", 250));

    timedBlock(attacker);

    assertThat(cleave.stacks(axes.bench.player, attacker)).isZero();
    assertThat(attacker.effect(SLOWNESS)).isNull();
  }

  private void learn(int level) {
    axes.bench.ability("axes", "blocking", AbilitySlot.THIRD, level);
    cleave = axes.bench.upgrade("axes", SunderingCleave.class, 1);
  }

  private EntityDamageByEntityEvent timedBlock(LivingRef from) {
    raise();
    return struck(from);
  }

  /** Right-clicks with the off-hand shield, which starts the timing window. */
  private void raise() {
    axes.bench.player.setBlocking(true);
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND,
        axes.bench.player.inventory().offHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  /** The attacker's melee hit lands on the raised shield, which takes all of it. */
  private EntityDamageByEntityEvent struck(LivingRef from) {
    BlockedDamage all = (double base) -> base;
    return BridgedPost.post(axes.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(axes.bench.player, from, from,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY, all));
  }
}
