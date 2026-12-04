package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedComboChain;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Excavation leading Unarmed, second ability: each clod that lands on a mob builds a combo stack on it, and your first
 * bare-handed punch on that mob cashes the stacks in as extra damage, so a fight opened from range starts built up.
 */
public final class ClodCombo extends PairAbility<ClodCombo.Config> {
  private final Marks stacks = new Marks();

  public ClodCombo(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
    requires(ExcavationClodHurler.ID);
    Clods.route(this, this::clod);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxStacksByLevel, level), 1);
    statLore(v, Format.f(getConfig().damagePerStack, 1), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    clod(Clods.of(e));
  }

  private void clod(@Nullable Clods.Hit hit) {
    if (hit != null && getActiveLevel(hit.owner()) > 0) {
      fire(hit.owner(), hit.target(), hit.impact(), false, hit);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef owner = Marks.meleeAttacker(e);
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    double built = stacks.spend(e, ClodCombo::bareHand);
    if (!Double.isNaN(built)) {
      fire(owner, e.entity(), e.entity().location(), false, new Punch(e, (int) built));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stacks.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Clods.Hit hit = context(Clods.Hit.class);
    PlayerRef player = use.player();
    int max = byLevel(getConfig().maxStacksByLevel, use.level());
    if (hit != null) {
      double before = stacks.peek(player, hit.target());
      int built = Math.min(max, (Double.isNaN(before) ? 0 : (int) before) + 1);
      stacks.mark(player, hit.target(), built, getConfig().holdMillis);
      ExcavationFidelity.layer(hit.target(), "dirt_pips", built, null, (int) (getConfig().holdMillis / 50L));
      UnarmedComboChain.feedback(this, player, hit.target().location(), built, max);
      return Outcome.INSTANT;
    }
    Punch punch = context(Punch.class);
    if (punch == null || punch.stacks() <= 0) {
      return Outcome.MISSED;
    }
    punch.event().setDamage(punch.event().damage() + (punch.stacks() * getConfig().damagePerStack));
    return Outcome.INSTANT;
  }

  private static boolean bareHand(ItemRef item) {
    return item == null || item.isEmpty() || item.type().isAir();
  }

  private record Punch(EntityDamageByEntityEvent event, int stacks) {
  }

  @ConfigDescription("Clod hits build combo stacks that your first punch on the mob cashes in.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most combo stacks clods build on one mob at levels 1, 2 and 3.", impact = "Higher values let a long volley build more.")
    int[] maxStacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Extra punch damage per stack cashed in.", impact = "Higher values make the opening punch hit harder.")
    double damagePerStack = 1D;
    @ConfigDoc(value = "Milliseconds the stacks wait for your punch after the last clod.", impact = "Higher values give you longer to close in.")
    long holdMillis = 8000L;
  }
}
