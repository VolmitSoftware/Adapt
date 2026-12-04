package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

public class KineticsPhalanxReach extends SimpleAdaptation<KineticsPhalanxReach.Config> {
  public static final Id ID = Id.adapt("kinetics/phalanx_reach");
  private final KineticsReach reach = new KineticsReach(this);

  public KineticsPhalanxReach() {
    super(ID);
    needs(PlatformNeed.item("iron_spear"));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("copper_spear"));
    setInterval(2000);
    pulseOwners(this::getInterval, this::reconcile);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    reconcile(player.player());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getReach(level), 2), 1);
  }

  @Override
  public void unregister() {
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    PlayerRef p = e.player();
    ItemRef held = p.inventory().item(e.newSlot());
    reconcileWith(p, held);
  }

  // Swaps, drops and clicks change the main hand without a held-slot event; reconcile once the hand has settled.
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    reconcileNextTick(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDropItemEvent e) {
    reconcileNextTick(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInventorySlotChangeEvent e) {
    if (e.slot() == e.player().inventory().heldSlot()) {
      reconcileNextTick(e.player());
    }
  }

  private void reconcileNextTick(PlayerRef p) {
    AdaptApi.scheduler().runEntity(p, () -> reconcile(p), 1L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerAnimationEvent e) {
    PlayerRef p = e.player();
    if (e.isCancelled() || e.animation() != PlayerAnimationEvent.Animation.ARM_SWING
        || !ItemKinds.isSpear(p.inventory().mainHand())) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    double range = p.attributeValue(Attributes.ENTITY_INTERACTION_RANGE);
    FxArgs.Builder args = FxArgs.builder().number("reach", getReach(level));
    if (Double.isFinite(range)) {
      args.number("range", range);
    }
    cue(p, new FxCue(KineticsMotionIds.CUE_REACH_ARC, args.build()), FxPriority.AMBIENT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> {
        });
  }

  private void reconcile(PlayerRef p) {
    if (p == null || !p.isOnline()) {
      return;
    }

    reconcileWith(p, p.inventory().mainHand());
  }

  private void reconcileWith(PlayerRef p, ItemRef mainHand) {
    boolean reaching = ItemKinds.isSpear(mainHand) || (ItemKinds.isMace(mainHand) && masterworked(p));
    reach.reconcile(p, reaching, getReach(getActiveLevel(p)));
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    reconcile(player);
  }

  private double getReach(int level) {
    return getConfig().reachBase + (getLevelPercent(level) * getConfig().reachFactor);
  }

  public static boolean shouldApplyReach(int activeLevel, boolean holdingSpear) {
    return activeLevel > 0 && holdingSpear;
  }

  @ConfigDescription("Spears strike farther in your hands.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base bonus entity-interaction reach in blocks while holding a spear.", impact = "Higher values extend spear strike range from level one.")
    double reachBase = 0.5;
    @ConfigDoc(value = "Additional reach in blocks granted as levels increase.", impact = "Higher values extend spear strike range further at max level.")
    double reachFactor = 1.25;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 2;
    }
  }
}
