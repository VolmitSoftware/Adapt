package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedComboChain;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Crafting leading Unarmed, second ability: Masterwork hand wraps add damage steps to bare handed punches, one for
 * every 25 Masterwork points up to a cap per level. The steps are their own bonus; Combo Chain's stack cap stays.
 */
public final class StitchedCombo extends PairAbility<StitchedCombo.Config> {
  public StitchedCombo(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_hide"));
    requires(UnarmedComboChain.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().stacksByLevel, level)), 1);
  }

  /** The damage steps wraps carry at {@code level}. */
  int stacks(ItemRef wraps, int level) {
    return Math.min(byLevel(getConfig().stacksByLevel, level), Forging.points(wraps) / Math.max(1, getConfig().pointsPerStack));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !player.inventory().mainHand().isEmpty()) {
      return;
    }
    ItemRef wraps = player.inventory().offHand();
    int level = getActiveLevel(player);
    if (Wraps.is(wraps) && Wraps.left(wraps) > 0 && level > 0 && stacks(wraps, level) > 0
        && Parents.learned(player, UnarmedComboChain.ID)) {
      fire(player, null, e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    int stacks = stacks(use.player().inventory().offHand(), use.level());
    if (e == null || stacks <= 0) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D + (stacks * getConfig().damagePerStack)));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Masterwork hand wraps add damage steps to bare handed punches, one per 25 Masterwork points.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most damage steps at levels 1, 2 and 3.", impact = "Higher values let better wraps hit harder.")
    int[] stacksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Masterwork points per damage step.", impact = "Lower values give steps to plainer wraps.")
    int pointsPerStack = 25;
    @ConfigDoc(value = "Damage each step adds, as a share of the punch.", impact = "Higher values make each step count for more.")
    double damagePerStack = 0.05D;
  }
}
