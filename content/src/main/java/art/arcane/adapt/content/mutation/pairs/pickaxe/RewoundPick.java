package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Chronos, first ability: when Unbreakable Pact holds the pickaxe at 1 durability, the wear it took
 * in the last stretch of time is wound back.
 */
public final class RewoundPick extends PairAbility<RewoundPick.Config> {
  private static final int MAX_ENTRIES = 512;
  private static final Rgb SAND_PALE = Rgb.of(0xE3CFA0);
  private final Map<UUID, Deque<Wear>> history = new ConcurrentHashMap<>();

  public RewoundPick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef player = e.player();
    if (!ItemKinds.isPickaxe(e.item()) || getActiveLevel(player) <= 0) {
      return;
    }
    if (PickaxeSignals.pactHeld(e)) {
      fire(player, null, player.location(), false, e);
      return;
    }
    if (e.isCancelled() || e.damage() <= 0) {
      return;
    }
    Deque<Wear> wear = history.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayDeque<>());
    wear.addLast(new Wear(System.currentTimeMillis(), e.damage(), e.item().type(), player.inventory().heldSlot()));
    while (wear.size() > MAX_ENTRIES) {
      wear.removeFirst();
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    history.remove(e.player().uuid());
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void tend(PlayerInteractEvent event) {
    PlayerRef player = event.player();
    if (PickaxeSignals.tendPick(event) && getActiveLevel(player) > 0
        && player.inventory().mainHand().damage() > 0 && history.containsKey(player.uuid())
        && fire(player, null, player.location(), false, event)) {
      event.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemDamageEvent e = context(PlayerItemDamageEvent.class);
    PlayerRef player = use.player();
    Deque<Wear> wear = history.get(player.uuid());
    ItemRef item = e == null ? player.inventory().mainHand() : e.item();
    if (wear == null || !ItemKinds.isPickaxe(item)) {
      return Outcome.MISSED;
    }
    long since = System.currentTimeMillis() - byLevel(getConfig().windowMillisByLevel, use.level());
    int restored = 0;
    Iterator<Wear> entries = wear.descendingIterator();
    while (entries.hasNext()) {
      Wear entry = entries.next();
      if (entry.at() < since) {
        break;
      }
      if (entry.tool().equals(item.type()) && entry.slot() == player.inventory().heldSlot()) {
        restored += Math.min(entry.damage(), item.damage() - restored);
      }
    }
    restored = Math.min(restored, item.damage());
    if (restored <= 0) {
      return Outcome.MISSED;
    }
    item.setDamage(item.damage() - restored);
    history.remove(player.uuid());
    if (e == null) {
      player.inventory().setMainHand(item);
    }
    Vec3 hand = FxAnchors.handOffset(player, Hand.MAIN_HAND);
    cue(player, new FxCue(PickaxesDeclarations.CUE_REWIND, FxArgs.builder().number("restored", restored).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.5F), 4, hand.x(), hand.y(), hand.z(), 0.08D, 0.04D)
            .particle(Particles.dust(SAND_PALE, 0.4F), 4, hand.x(), hand.y(), hand.z(), 0.08D, 0.04D)
            .sound(Sounds.BLOCK_LEVER_CLICK, 0.4F, 1.5F)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.35F, 1.6F));
    return Outcome.INSTANT;
  }

  record Wear(long at, int damage, Id tool, int slot) {
  }

  @ConfigDescription("Sneak and right-click air to rewind wear from the pick type in this slot. Unbreakable Pact triggers the same rewind at the last point of durability.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far back the wound back wear reaches at levels 1, 2 and 3, in milliseconds.", impact = "Higher values restore more durability.")
    long[] windowMillisByLevel = {30_000L, 60_000L, 120_000L};

    public Config() {
      cooldownMillisByLevel = new long[]{120_000L, 90_000L, 60_000L};
    }
  }
}
