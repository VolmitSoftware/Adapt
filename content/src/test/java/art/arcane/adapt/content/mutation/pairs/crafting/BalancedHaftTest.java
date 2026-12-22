package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.ShieldDisableEvent;
import art.arcane.adapt.platform.item.ItemRef;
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
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Axes, second ability: Balanced Haft speeds up the swing of axes the crafter made. */
class BalancedHaftTest {
  private static final int GAP_TICKS = 3;

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillAxes.class, "axes");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void holdingAnAxeYouCraftedSwingsAFifthFasterAtTheFirstLevel() {
    BalancedHaft haft = learn(1);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.BALANCED_HAFT);

    hold(marked());

    assertThat(bonus(haft)).isCloseTo(0.2D, within(1.0E-9D));
    assertThat(cues).isNotEmpty();
  }

  @Test
  void theTopLevelSwingsHalfAgainAsFast() {
    BalancedHaft haft = learn(3);

    hold(marked());

    assertThat(bonus(haft)).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void anAxeSomeoneElseCraftedGetsNoBonus() {
    BalancedHaft haft = learn(3);
    ItemRef axe = FakeItem.tool("iron_axe", 250);
    Forging.stamp(axe, craft.bench.platform.player("Smith", 5D, 61D, 5D));

    hold(axe);

    assertThat(bonus(haft)).isZero();
  }

  @Test
  void theBonusLeavesWithTheAxe() {
    BalancedHaft haft = learn(3);
    hold(marked());

    hold(FakeItem.of("stick"));

    assertThat(bonus(haft)).isZero();
  }

  @Test
  void aSwingAtAPlayerCountsAtThePlayerRate() {
    learn(3);
    hold(marked());
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 1.5D);
    FakePlayer victim = craft.bench.platform.player("Victim", 0.5D, 61D, 2.5D);
    double speed = AdaptAttributeService.get().value(craft.bench.player, Attributes.ATTACK_SPEED);

    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);
    craft.bench.advance(GAP_TICKS);
    EntityDamageByEntityEvent hit = craft.bench.kit.hit(craft.bench.player, victim, 10D, false);

    double full = BalancedHaft.swingShare(BalancedHaft.charge(GAP_TICKS, speed));
    double capped = BalancedHaft.swingShare(BalancedHaft.charge(GAP_TICKS, speed * 1.25D / 1.5D));
    assertThat(capped).isLessThan(full);
    assertThat(hit.damage()).isCloseTo(10D * capped / full, within(1.0E-9D));
  }

  @Test
  void aSwingAtACreatureKeepsItsFullDamage() {
    learn(3);
    hold(marked());
    FakeLiving first = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 1.5D);
    FakeLiving second = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2.5D);

    craft.bench.kit.hit(craft.bench.player, first, 10D, false);
    craft.bench.advance(GAP_TICKS);

    assertThat(craft.bench.kit.hit(craft.bench.player, second, 10D, false).damage()).isEqualTo(10D);
  }

  @Test
  void aShieldYouDisabledCannotBeDisabledByYouAgainSoon() {
    learn(1);
    hold(marked());
    FakePlayer defender = craft.bench.platform.player("Defender", 0.5D, 61D, 2.5D);

    assertThat(disable(defender, craft.bench.player).isCancelled()).isFalse();
    assertThat(disable(defender, craft.bench.player).isCancelled()).isTrue();
  }

  @Test
  void anotherAttackerCanStillDisableThatShield() {
    learn(1);
    hold(marked());
    FakePlayer defender = craft.bench.platform.player("Defender", 0.5D, 61D, 2.5D);
    FakePlayer other = craft.bench.platform.player("Other", 1.5D, 61D, 2.5D);
    other.holding(FakeItem.tool("iron_axe", 250));

    disable(defender, craft.bench.player);

    assertThat(disable(defender, other).isCancelled()).isFalse();
  }

  private BalancedHaft learn(int level) {
    return craft.ability(AbilitySlot.SECOND, level, BalancedHaft.class);
  }

  private ItemRef marked() {
    ItemRef axe = FakeItem.tool("iron_axe", 250);
    Forging.stamp(axe, craft.bench.player);
    return axe;
  }

  private void hold(ItemRef item) {
    craft.bench.player.holding(item);
    craft.bench.adapt.post(new PlayerItemHeldEvent(craft.bench.player, 0, 0));
    craft.bench.advance(1);
  }

  private double bonus(BalancedHaft haft) {
    AttributeMod mod = craft.bench.player.modifier(Attributes.ATTACK_SPEED,
        AdaptAttributeService.get().modifierKey(haft.getId().toString(), "balanced_haft"));
    return mod == null ? 0D : mod.amount();
  }

  private ShieldDisableEvent disable(FakePlayer defender, FakePlayer attacker) {
    return craft.bench.adapt.post(new ShieldDisableEvent(defender, FakeItem.of("shield"), attacker, 100));
  }
}
