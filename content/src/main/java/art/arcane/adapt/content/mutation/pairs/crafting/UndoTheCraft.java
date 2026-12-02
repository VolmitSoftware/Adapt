package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;

/** Crafting leading Chronos, first ability: taking apart a piece you crafted a moment ago gives back nearly all of it. */
public final class UndoTheCraft extends PairAbility<UndoTheCraft.Config> {
  private static final DataKey<Long> CRAFTED_AT = DataKey.adapt("crafted_at", DataCodecs.LONG);
  private Subscription salvageKey = Subscription.NONE;

  public UndoTheCraft(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hopper"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    ItemRef result = e.result();
    if (result == null || result.isEmpty() || result.maxStackSize() > 1 || getActiveLevel(e.player()) <= 0) {
      return;
    }
    ItemRef stamped = result.copy();
    Forging.stamp(stamped, e.player());
    stamped.data().set(CRAFTED_AT, System.currentTimeMillis());
    e.setResult(stamped);
  }

  @Override
  protected void onRuntimeActivated() {
    salvageKey = CraftingDeconstruction.PRESSES.takeover(this, (PlayerRef p) -> salvage(p, false));
  }

  @Override
  public void unregister() {
    salvageKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.hand() == Hand.OFF_HAND || !BindingRoute.vanilla(e.player(), CraftingDeclarations.BIND_DECONSTRUCTION)) {
      return;
    }
    if (salvage(e.player(), true)) {
      e.setCancelled(true);
    }
  }

  private boolean salvage(PlayerRef player, boolean gesture) {
    if ((gesture && !player.isSneaking()) || !Salvage.SHEARS.equals(player.inventory().mainHand().type())
        || getActiveLevel(player) <= 0) {
      return false;
    }
    ItemEntityRef drop = Salvage.lookedAt(player);
    return drop != null && Forging.craftedBy(drop.item(), player) && canSnatchItem(player, drop)
        && fire(player, null, drop.location(), false, drop);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemEntityRef drop = context(ItemEntityRef.class);
    if (drop == null || !drop.isValid()) {
      return Outcome.MISSED;
    }
    ItemRef source = drop.item().copy();
    Long craftedAt = source.data().get(CRAFTED_AT);
    if (craftedAt == null
        || System.currentTimeMillis() - craftedAt > byLevel(getConfig().windowMillisByLevel, use.level())) {
      return Outcome.MISSED;
    }
    List<ItemRef> materials = Salvage.materials(source, byLevel(getConfig().shareByLevel, use.level()));
    if (materials.isEmpty()) {
      return Outcome.MISSED;
    }
    Salvage.replace(drop, materials);
    Salvage.wear(player, player.inventory().mainHand(), 8 * source.amount());
    cue(drop.location(), CraftingDeconstruction.deconstructCue(source, false, true, null), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.REVERSE_PORTAL, 16, 0, 0.1D, 0, 0.2D, 0.05D)
        .sound(Sounds.BLOCK_BEEHIVE_SHEAR, 0.8F, 0.6F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Taking apart a piece you crafted a short while ago gives back more of its ingredients.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the ingredients given back inside the window at levels 1, 2 and 3.", impact = "Higher values refund more; 1 undoes the craft fully.")
    double[] shareByLevel = {0.75D, 0.9D, 1D};
    @ConfigDoc(value = "How long after the craft the larger refund lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave more time to change your mind.")
    long[] windowMillisByLevel = {120_000L, 300_000L, 600_000L};
  }
}
