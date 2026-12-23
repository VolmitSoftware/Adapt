package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.CueClients;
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
import static org.assertj.core.api.Assertions.within;

/** Axes leading Blocking, first ability: Axe and Board stores blocked damage and gives it back on the next swing. */
class AxeAndBoardTest {
  @TempDir
  Path data;

  private AxesBench axes;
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
    GuardStacks.clear();
    axes.close();
  }

  @Test
  void aBlockedHitStoresItsDamageBeforeTheBlock() {
    axes.bench.ability("axes", "blocking", AbilitySlot.FIRST, 1);

    EntityDamageByEntityEvent hit = blocked(attacker, 6D);

    assertThat(hit.blockedDamage()).isEqualTo(6D);
    assertThat(GuardStacks.held(axes.bench.player)).isEqualTo(6D);
  }

  @Test
  void theFirstLevelStoresAtMostTwenty() {
    axes.bench.ability("axes", "blocking", AbilitySlot.FIRST, 1);
    blocked(attacker, 15D);
    blocked(attacker, 15D);
    assertThat(GuardStacks.held(axes.bench.player)).isEqualTo(20D);
  }

  @Test
  void theTopLevelStoresMore() {
    axes.bench.ability("axes", "blocking", AbilitySlot.FIRST, 3);
    blocked(attacker, 15D);
    blocked(attacker, 15D);
    blocked(attacker, 15D);
    assertThat(GuardStacks.held(axes.bench.player)).isEqualTo(40D);
  }

  @Test
  void theReleaseLandsOnTheStruckCreatureAndEveryArcTarget() {
    axes.bench.ability("axes", "blocking", AbilitySlot.FIRST, 1);
    SunderingCleave cleave = axes.bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving side = MutationKit.zombie(axes.bench.world, 1.2D, SignatureBench.Y, 2.8D);
    blocked(attacker, 10D);
    axes.bench.player.setBlocking(false);
    int before = cleave.stacks(axes.bench.player, side);

    axes.bench.kit.hit(axes.bench.player, attacker, 2D, false);
    axes.bench.advance(2);

    assertThat(attacker.damageTaken()).isCloseTo(5D, within(1.0E-6D));
    assertThat(side.damageTaken()).isCloseTo(2D * cleave.getDamageShare(1) + 5D, within(1.0E-6D));
    assertThat(cleave.stacks(axes.bench.player, side)).isGreaterThan(before + 1);
    assertThat(GuardStacks.held(axes.bench.player)).isZero();
  }

  @Test
  void theTopLevelReleasesTheWholeStore() {
    axes.bench.ability("axes", "blocking", AbilitySlot.FIRST, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    blocked(attacker, 10D);
    axes.bench.player.setBlocking(false);

    axes.bench.kit.hit(axes.bench.player, attacker, 2D, false);
    axes.bench.advance(2);

    assertThat(attacker.damageTaken()).isCloseTo(10D, within(1.0E-6D));
  }

  @Test
  void theStoreClearsAfterThreeSeconds() {
    axes.bench.ability("axes", "blocking", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    blocked(attacker, 10D);
    axes.bench.player.setBlocking(false);

    axes.bench.advance(62);
    axes.bench.kit.hit(axes.bench.player, attacker, 2D, false);
    axes.bench.advance(2);

    assertThat(GuardStacks.held(axes.bench.player)).isZero();
    assertThat(attacker.damageTaken()).isZero();
  }

  @Test
  void farmedMobsStoreNothing() {
    axes.bench.ability("axes", "blocking", AbilitySlot.FIRST, 3);
    MobOrigin.record(attacker, CreatureSpawnEvent.Reason.SPAWNER);

    blocked(attacker, 10D);

    assertThat(GuardStacks.held(axes.bench.player)).isZero();
  }

  @Test
  void withoutAnAxeInHandNothingIsStored() {
    axes.bench.ability("axes", "blocking", AbilitySlot.FIRST, 3);
    axes.bench.player.holding(FakeItem.tool("iron_sword", 250));

    blocked(attacker, 10D);

    assertThat(GuardStacks.held(axes.bench.player)).isZero();
  }

  @Test
  void whereTheStoreCueIsNotAttachedAClientWithTheModHearsTheBoardTakeIt() {
    axes.bench.ability("axes", "blocking", AbilitySlot.FIRST, 1);
    CueClients clients = CueClients.install(axes.bench.adapt, axes.bench.player);
    clients.plain(2.5D, SignatureBench.Y, 2.5D);

    blocked(attacker, 6D);

    assertThat(axes.bench.player.heardSounds()).containsOnlyOnce(Sounds.BLOCK_WOOD_PLACE);
  }

  /** The attacker's melee hit lands on the raised shield, which takes all of it. */
  private EntityDamageByEntityEvent blocked(LivingRef from, double damage) {
    axes.bench.player.setBlocking(true);
    BlockedDamage all = (double base) -> base;
    return BridgedPost.post(axes.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(axes.bench.player, from, from,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY, all));
  }
}
