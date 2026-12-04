package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Chronos, first ability: a critical sword hit spends stored time from a chrono bottle you carry and
 * winds your next swing up at once, so it lands fully charged.
 */
public final class StolenSecond extends PairAbility<StolenSecond.Config> {
  private static final String SURGE_SLOT = "surge";
  private static final int STORAGE_SLOTS = 36;
  private static final int OFF_HAND_SLOT = 40;

  private final Set<UUID> surging = ConcurrentHashMap.newKeySet();

  public StolenSecond(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
    requires(ChronosTimeInABottle.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(getConfig().spentSeconds * 1000D, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    if (surging.remove(player.uuid())) {
      AdaptAttributeService.get().remove(player, getId().toString(), SURGE_SLOT, Attributes.ATTACK_SPEED);
    }
    if (e.isCritical() && bottleSlot(player) >= 0) {
      fire(player, combat.target(), combat.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PlayerInventoryRef inventory = player.inventory();
    int slot = bottleSlot(player);
    if (slot < 0) {
      return Outcome.MISSED;
    }
    ItemRef bottle = inventory.item(slot).copy();
    ChronoTimeBottle.setStoredSeconds(bottle, Math.max(0D, ChronoTimeBottle.getStoredSeconds(bottle) - getConfig().spentSeconds));
    inventory.setItem(slot, bottle);
    ClientStatePort client = ClientStatePort.current();
    if (client.renders(player)) {
      AdaptApi.scheduler().runEntity(player, () -> client.attackCharge(player, 1F), 1L);
    } else {
      surging.add(player.uuid());
      AdaptAttributeService.get().applyTimed(player, getId().toString(), SURGE_SLOT, Attributes.ATTACK_SPEED,
          getConfig().attackSpeedSurge, AttributeOperation.ADD_MULTIPLIED_BASE, getConfig().surgeTicks);
    }
    cue(player.location().add(0, 1, 0), FxCue.of(SwordsPairCues.STOLEN_SECOND), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
        .particle(Particles.REVERSE_PORTAL, 10, 0.3D, 0.5D, 0.3D, 0.05D, 0D));
    return Outcome.INSTANT;
  }

  /** The inventory or off-hand slot of a chrono bottle holding at least the time one use spends, or -1. */
  private int bottleSlot(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    int size = Math.min(STORAGE_SLOTS, inventory.size());
    for (int slot = 0; slot < size; slot++) {
      if (charged(inventory.item(slot))) {
        return slot;
      }
    }
    return inventory.size() > OFF_HAND_SLOT && charged(inventory.item(OFF_HAND_SLOT)) ? OFF_HAND_SLOT : -1;
  }

  private boolean charged(ItemRef item) {
    return item != null && !item.isEmpty() && ChronoTimeBottle.isBindableItem(item)
        && ChronoTimeBottle.getStoredSeconds(item) >= getConfig().spentSeconds;
  }

  @ConfigDescription("A critical sword hit spends bottled time to wind your next swing up at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stored seconds one use takes from a chrono bottle.", impact = "Higher values drain bottles faster.")
    double spentSeconds = 2D;
    @ConfigDoc(value = "Attack speed added, as a multiple of your base, until your next sword hit.", impact = "Higher values wind the next swing up faster; 9 charges it within a tick.")
    double attackSpeedSurge = 9D;
    @ConfigDoc(value = "Most ticks the swing surge waits for your next sword hit.", impact = "Higher values give more time to land the charged hit.")
    int surgeTicks = 60;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 4_500L, 3_000L};
    }
  }
}
