package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.adaptation.discovery.DiscoveryRelicAppraiser;
import art.arcane.adapt.content.adaptation.discovery.RelicAppraisal;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.item.TimeBottleFill;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Chronos, second ability: appraising a relic also stores time in the Time in a Bottle you carry,
 * more for rarer finds.
 */
public final class TimewornRelics extends PairAbility<TimewornRelics.Config> {
  private Subscription appraiseHook = Subscription.NONE;

  private final Map<UUID, Id> appraising = playerState();

  public TimewornRelics(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(seconds(level) * 1000D, 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    Subscription before = DiscoveryRelicAppraiser.PRESSES.before(this, this::beforeAppraisal);
    Subscription after = DiscoveryRelicAppraiser.PRESSES.after(this, this::afterAppraisal);
    appraiseHook = () -> {
      before.cancel();
      after.cancel();
    };
  }

  @Override
  public void unregister() {
    appraiseHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    if (RelicAppraisal.isAppraisalClick(e)) {
      beforeAppraisal(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    afterAppraisal(e.player());
  }

  private void beforeAppraisal(PlayerRef player) {
    ItemRef hand = player.inventory().mainHand();
    if (getActiveLevel(player) > 0 && !hand.isEmpty() && DiscoveryRelicAppraiser.isAppraisable(hand)
        && !RelicAppraisal.isAppraised(hand)) {
      appraising.put(player.uuid(), hand.type());
    }
  }

  private void afterAppraisal(PlayerRef player) {
    Id relic = appraising.remove(player.uuid());
    if (relic != null && RelicAppraisal.isAppraised(player.inventory().mainHand())) {
      fire(player, null, player.location(), false, relic);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Id relic = context(Id.class);
    PlayerRef player = use.player();
    if (relic == null) {
      return Outcome.MISSED;
    }
    List<ItemRef> contents = player.inventory().contents();
    for (int slot = 0; slot < contents.size(); slot++) {
      ItemRef item = contents.get(slot);
      if (item == null || item.isEmpty() || !ChronoTimeBottle.isBindableItem(item)) {
        continue;
      }
      double weight = DiscoveryRelicAppraiser.rarityWeight(relic, 1D, getConfig().headShare, getConfig().trimShare,
          getConfig().sherdShare);
      double before = ChronoTimeBottle.getStoredSeconds(item);
      double stored = Math.min(getConfig().maxStoredSeconds, before + seconds(use.level()) * weight);
      ChronoTimeBottle.setStoredSeconds(item, stored);
      player.inventory().setItem(slot, item);
      double cap = Math.max(1D, getConfig().maxStoredSeconds);
      TimeBottleFill.pour(player, slot, before / cap, stored / cap);
      cue(player, FxCue.of(DiscoveryDeclarations.CUE_BOTTLE_POUR), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter emitter) -> emitter.burst(Particles.END_ROD, 8, 0.4D));
      return Outcome.INSTANT;
    }
    return Outcome.MISSED;
  }

  double seconds(int level) {
    return Math.max(0D, byLevel(getConfig().secondsByLevel, level));
  }

  @ConfigDescription("Appraising a relic also stores time in the Time in a Bottle you carry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Seconds stored for a music disc, the rarest relic, at levels 1, 2 and 3.", impact = "Higher values store more time per relic.")
    double[] secondsByLevel = {30D, 60D, 90D};
    @ConfigDoc(value = "Share of the time a mob head stores.", impact = "Higher values make heads store more.")
    double headShare = 0.75D;
    @ConfigDoc(value = "Share of the time an armor trim template stores.", impact = "Higher values make trims store more.")
    double trimShare = 0.5D;
    @ConfigDoc(value = "Share of the time a pottery sherd stores.", impact = "Higher values make sherds store more.")
    double sherdShare = 0.25D;
    @ConfigDoc(value = "Most seconds a bottle can hold through this ability.", impact = "Lower values cap the stored time.")
    double maxStoredSeconds = 600D;
  }
}
