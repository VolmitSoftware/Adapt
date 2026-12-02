package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.PressChain;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryRelicAppraiser;
import art.arcane.adapt.content.adaptation.discovery.RelicAppraisal;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Discovery leading Crafting, third ability: gear you found in a structure chest can be appraised. Appraising it pays
 * experience and breaks it into its materials, as Deconstruction would.
 */
public final class AppraisedSalvage extends PairAbility<AppraisedSalvage.Config> {
  private Subscription appraiseHook = Subscription.NONE;

  static final DataKey<Byte> FOUND = DataKey.adapt("found_in_structure", DataCodecs.BYTE);

  public AppraisedSalvage(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_nugget"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, experience(level), 1);
    statLore(v, Format.pc(materialShare(level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerLootGenerateEvent e) {
    Loc at = e.location();
    if (getActiveLevel(e.player()) <= 0 || at.world() == null) {
      return;
    }
    AdaptApi.scheduler().runAt(at, () -> stamp(at.world().blockAt(at)), 1);
  }

  /** Marks every piece of gear in the freshly rolled chest as found in a structure. */
  static void stamp(BlockRef chest) {
    InventoryRef loot = chest.container();
    if (loot == null) {
      return;
    }
    for (int slot = 0; slot < loot.size(); slot++) {
      ItemRef item = loot.item(slot);
      if (item != null && !item.isEmpty() && item.maxDamage() > 0 && !item.data().has(FOUND)) {
        item.data().set(FOUND, (byte) 1);
        loot.setItem(slot, item);
      }
    }
  }

  @Override
  protected void onRuntimeActivated() {
    appraiseHook = DiscoveryRelicAppraiser.PRESSES.before(this, (PlayerRef player) -> salvage(player, PressChain.PRESSED));
  }

  @Override
  public void unregister() {
    appraiseHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(PlayerInteractEvent e) {
    if (RelicAppraisal.isAppraisalClick(e)) {
      salvage(e.player(), e);
    }
  }

  private void salvage(PlayerRef player, Object context) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef hand = player.inventory().mainHand();
    if (!hand.isEmpty() && hand.data().has(FOUND) && !RelicAppraisal.isAppraised(hand)) {
      fire(player, null, player.location(), false, context);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    CraftingDeconstruction deconstruction = PairAbility.owned(CraftingDeconstruction.ID, CraftingDeconstruction.class);
    PlayerRef player = use.player();
    ItemRef hand = player.inventory().mainHand();
    if ((e == null && context(PressChain.Pressed.class) == null) || deconstruction == null) {
      return Outcome.MISSED;
    }
    List<ItemRef> offerings = deconstruction.getDeconstructionOfferings(hand);
    if (offerings.isEmpty()) {
      return Outcome.MISSED;
    }
    if (e != null) {
      e.setCancelled(true);
    }
    player.inventory().setMainHand(AdaptApi.platform().host().items().empty());
    double share = materialShare(use.level());
    for (ItemRef offering : offerings) {
      int amount = (int) Math.floor(offering.amount() * share);
      if (amount > 0) {
        PairFinds.give(player, offering.copyWithAmount(amount));
      }
    }
    player.giveExp(experience(use.level()));
    cue(player.location().add(0D, 1D, 0D), new FxCue(Id.adapt("discovery/salvage"), FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.ENCHANT, 12, 0.4D));
    return Outcome.INSTANT;
  }

  int experience(int level) {
    return Math.max(0, byLevel(getConfig().experienceByLevel, level));
  }

  double materialShare(int level) {
    return Math.max(0D, Math.min(1D, byLevel(getConfig().materialShareByLevel, level)));
  }

  @ConfigDescription("Gear found in structure chests can be appraised for experience and broken into its materials.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience points per appraised piece at levels 1, 2 and 3.", impact = "Higher values pay more per piece.")
    int[] experienceByLevel = {5, 8, 12};
    @ConfigDoc(value = "Share of the materials given back at levels 1, 2 and 3.", impact = "Higher values give more materials back.")
    double[] materialShareByLevel = {0.5D, 0.75D, 1D};
  }
}
