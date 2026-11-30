package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Enchanting, second ability: a chrono bottle used on an anvil spends stored time so that, for a
 * minute, your anvil work there costs as if the item had never been worked.
 */
public final class UnworkedIron extends PairAbility<UnworkedIron.Config> {
  private final Map<UUID, Long> unworkedUntil = new ConcurrentHashMap<>();

  public UnworkedIron(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().costSecondsByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    if (e.isCancelled() || e.action() != InteractAction.RIGHT_CLICK_BLOCK || clicked == null || e.hand() == null
        || !clicked.type().path().endsWith("anvil") || getActiveLevel(player) <= 0 || !AuraKit.bottles(player)
        || AuraKit.stored(player, e.hand()) < byLevel(getConfig().costSecondsByLevel, getActiveLevel(player))) {
      return;
    }
    if (fire(player, null, clicked.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    PlayerRef player = use.player();
    if (e == null || e.hand() == null || !AuraKit.spend(player, e.hand(), byLevel(getConfig().costSecondsByLevel, use.level()))) {
      return Outcome.MISSED;
    }
    unworkedUntil.put(player.uuid(), System.currentTimeMillis() + getConfig().windowMillis);
    ChronosTimeInABottle.blockUseFx(this, e.clickedBlock(), e.clickedBlock().location().add(0.5D, 1D, 0.5D), player);
    return Outcome.lasting(player, (int) (getConfig().windowMillis / 50L));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareAnvilEvent e) {
    PlayerRef player = e.player();
    Long until = unworkedUntil.get(player.uuid());
    if (until == null) {
      return;
    }
    if (until < System.currentTimeMillis()) {
      unworkedUntil.remove(player.uuid(), until);
      return;
    }
    if (e.repairCost() > getConfig().freshCostCap) {
      e.setRepairCost(getConfig().freshCostCap);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    unworkedUntil.remove(e.player().uuid());
  }

  @ConfigDescription("A chrono bottle on an anvil wipes the prior work penalty of your anvil jobs for a minute.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stored bottle seconds the wipe costs at levels 1, 2 and 3.", impact = "Lower values make the wipe cheaper.")
    double[] costSecondsByLevel = {60D, 45D, 30D};
    @ConfigDoc(value = "How long the wipe holds, in milliseconds.", impact = "Higher values cover more anvil jobs.")
    long windowMillis = 60_000L;
    @ConfigDoc(value = "Highest level cost an anvil job may show during the wipe, standing in for an unworked item.", impact = "Lower values make worked items cheaper still.")
    int freshCostCap = 5;
  }
}
