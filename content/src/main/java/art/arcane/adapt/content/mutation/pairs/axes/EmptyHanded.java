package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Unarmed, second ability: for a few seconds after you throw your axe, bare hand hits add Sunder stacks,
 * and an axe that comes back meanwhile goes into the inventory instead of the empty hand.
 */
public final class EmptyHanded extends PairAbility<EmptyHanded.Config> {
  private static final int STORAGE_SLOTS = 36;
  private final Map<UUID, Throw> thrown = new ConcurrentHashMap<>();

  public EmptyHanded(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
    requires(Worldsplitter.ID);
  }

  @Override
  protected void onRuntimeActivated() {
  }

  @Override
  public void unregister() {
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    thrown(e.player());
  }

  private void thrown(PlayerRef player) {
    if (getActiveLevel(player) > 0 && AxesKit.justThrown(player) != null) {
      thrown.put(player.uuid(), new Throw(System.currentTimeMillis(), player.inventory().heldSlot()));
      AxeFidelity.layer(player, AxesDeclarations.LAYER_GRIP_GLOW, 1,
          (int) (byLevel(getConfig().windowMillisByLevel, getActiveLevel(player)) / 50L));
    }
  }

  /** Worldsplitter puts a landed axe straight back into an empty hand, so it is moved aside a tick later. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = AxesKit.thrower(e.projectile());
    if (player != null && windowOpen(player, getActiveLevel(player))) {
      AdaptApi.scheduler().runEntity(player, () -> stow(player), 1L);
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e);
    if (hit == null) {
      return;
    }
    ItemRef hand = hit.attacker().inventory().mainHand();
    if ((hand == null || hand.isEmpty()) && windowOpen(hit.attacker(), hit.level())) {
      fire(hit.attacker(), hit.target(), hit.target().location(), false);
    }
  }

  private boolean windowOpen(PlayerRef player, int level) {
    Throw last = thrown.get(player.uuid());
    return level > 0 && last != null
        && System.currentTimeMillis() - last.at() <= byLevel(getConfig().windowMillisByLevel, level);
  }

  /**
   * Moves the axe back in the slot it was thrown from to another free slot while the window lasts; a full inventory
   * leaves it. A player who changed slots since holds something else.
   */
  private void stow(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    ItemRef hand = inventory.mainHand();
    Throw last = thrown.get(player.uuid());
    if (last == null || inventory.heldSlot() != last.slot() || hand == null || !ItemKinds.isAxe(hand)
        || !windowOpen(player, getActiveLevel(player))) {
      return;
    }
    for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
      ItemRef there = inventory.item(slot);
      if (slot != inventory.heldSlot() && (there == null || there.isEmpty())) {
        inventory.setItem(slot, hand);
        inventory.setMainHand(AdaptApi.platform().host().items().empty());
        return;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    thrown.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    SunderingCleave cleave = AxesKit.sunderingCleave(use.player());
    return use.target() != null && cleave != null && cleave.shred(use.player(), use.target()) ? Outcome.INSTANT
        : Outcome.MISSED;
  }

  private record Throw(long at, int slot) {
  }

  @ConfigDescription("Bare hand hits add Sunder stacks for a few seconds after you throw your axe, which comes back into the inventory meanwhile.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after a throw bare hand hits Sunder, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to punch.")
    long[] windowMillisByLevel = {6000L, 9000L, 12_000L};
  }
}
