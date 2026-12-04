package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.stealth.StealthArmorLayer;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ghost's Armor refilling faster: while Umbral Form builds its layer and {@link #sheltered} holds, a second layer of
 * this ability builds beside it at a share of Umbral Form's rate and size, and the next hit breaks both. The cue plays
 * once, when the second layer fills.
 */
abstract class GhostRefill<C extends PairAbility.Config> extends PairAbility<C> {
  private final Map<UUID, Double> layers = new ConcurrentHashMap<>();
  private final Map<UUID, Long> nextPulse = new ConcurrentHashMap<>();

  protected GhostRefill(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
    requires(UmbralForm.ID);
  }

  /** Whether the place the player stands in speeds the refill. */
  protected abstract boolean sheltered(PlayerRef player);

  /** How much faster the layer refills at {@code level}, as a share of Umbral Form's own rate. */
  protected abstract double share(int level);

  @Handle(priority = EventPriority.MONITOR)
  public void charge(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking()) {
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextPulse.get(player.uuid());
    if (next != null && now < next) {
      return;
    }
    nextPulse.put(player.uuid(), now + 250L);
    int level = getActiveLevel(player);
    UmbralForm umbral = StealthKit.enabled(UmbralForm.ID, UmbralForm.class);
    int umbralLevel = umbral == null ? 0 : umbral.getActiveLevel(player);
    if (level <= 0 || umbralLevel <= 0 || !StealthKit.melded(player) || !sheltered(player)) {
      return;
    }
    double share = share(level);
    double maximum = umbral.getMaxArmor(umbralLevel) * share;
    double before = layers.getOrDefault(player.uuid(), 0D);
    double after = StealthArmorLayer.charge(this, player, before, maximum, umbral.getArmorPerPulse(umbralLevel) * share);
    layers.put(player.uuid(), after);
    if (before < maximum - 1.0E-4D && after >= maximum - 1.0E-4D) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void broke(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.damage() <= 0D || StealthArmorLayer.bypassesArmor(e)) {
      return;
    }
    Double layer = layers.remove(player.uuid());
    if (layer != null && StealthArmorLayer.isConsumableCharge(layer)) {
      StealthArmorLayer.clear(this, player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void left(PlayerQuitEvent e) {
    layers.remove(e.player().uuid());
    nextPulse.remove(e.player().uuid());
    StealthArmorLayer.clear(this, e.player());
  }

  /** An unlearned ability drops its layer, so a relearned one builds and lands from empty. */
  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level <= 0 && layers.remove(player.uuid()) != null) {
      StealthArmorLayer.clear(this, player);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    cue(use.player().location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("plate_lock")), FxPriority.TRAIL, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx
        .ring(Particles.SQUID_INK, 0.6D, 8, 0.05D));
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    layers.clear();
    nextPulse.clear();
    super.unregister();
  }
}
