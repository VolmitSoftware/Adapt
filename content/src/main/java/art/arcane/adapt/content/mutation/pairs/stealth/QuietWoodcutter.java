package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BreakSoundPort;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.adaptation.stealth.StealthSmoke;
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Axes, third ability: while Shadowmeld hides you, logs you chop with an axe keep the veil on you, and
 * the falling wood alerts nothing: mobs hunting you drop the hunt. A few logs per meld.
 */
public final class QuietWoodcutter extends PairAbility<QuietWoodcutter.Config> {
  private static final int SILENCED_TICKS = 40;
  private final Map<UUID, Integer> chopped = new ConcurrentHashMap<>();

  public QuietWoodcutter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
    requires(StealthShadowmeld.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().logsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.isCancelled() || level <= 0 || !ItemKinds.isLog(e.block().type())
        || !ItemKinds.isAxe(player.inventory().mainHand()) || !StealthKit.melded(player)
        || chopped.getOrDefault(player.uuid(), 0) >= byLevel(getConfig().logsByLevel, level)) {
      return;
    }
    fire(player, null, e.block().center(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    chopped.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    chopped.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    chopped.merge(player.uuid(), 1, Integer::sum);
    StealthVeil.veil(player);
    BreakSoundPort.current().silence(player, SILENCED_TICKS);
    StealthSmoke.shakeOff(player, getConfig().hushRadius);
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && player.isSneaking()) {
        StealthVeil.veil(player);
      }
    }, 1);
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    chopped.clear();
    super.unregister();
  }

  @ConfigDescription("Chopping logs with an axe while Shadowmeld hides you keeps you veiled and alerts nothing.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Logs you can chop per meld at levels 1, 2 and 3.", impact = "Higher values fell bigger trees unseen.")
    int[] logsByLevel = {4, 8, 16};
    @ConfigDoc(value = "Reach in blocks of the mobs the falling wood does not alert.", impact = "Higher values hush more mobs.")
    double hushRadius = 16D;
  }
}
