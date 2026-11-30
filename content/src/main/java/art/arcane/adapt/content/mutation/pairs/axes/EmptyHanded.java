package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Axes leading Unarmed, second ability: for a few seconds after you throw your axe, bare hand hits add Sunder stacks. */
public final class EmptyHanded extends PairAbility<EmptyHanded.Config> {
  private final Map<UUID, Long> thrownAt = new ConcurrentHashMap<>();

  public EmptyHanded(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && AxesKit.justThrown(player) != null) {
      thrownAt.put(player.uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e);
    if (hit == null) {
      return;
    }
    ItemRef hand = hit.attacker().inventory().mainHand();
    Long at = thrownAt.get(hit.attacker().uuid());
    if ((hand == null || hand.isEmpty()) && at != null
        && System.currentTimeMillis() - at <= byLevel(getConfig().windowMillisByLevel, hit.level())) {
      fire(hit.attacker(), hit.target(), hit.target().location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    thrownAt.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    SunderingCleave cleave = AxesKit.sunderingCleave(use.player());
    return use.target() != null && cleave != null && cleave.shred(use.player(), use.target()) ? Outcome.INSTANT
        : Outcome.MISSED;
  }

  @ConfigDescription("Bare hand hits add Sunder stacks for a few seconds after you throw your axe.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after a throw bare hand hits Sunder, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to punch.")
    long[] windowMillisByLevel = {3_000L, 4_000L, 5_000L};
  }
}
