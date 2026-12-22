package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Swords, second ability: bleed pulses on a mob pinned in your field are held back, and land together,
 * multiplied, when the field lets it go. Witherblade carries the bleed once both lines are mutated.
 */
public final class HeldBleed extends PairAbility<HeldBleed.Config> {
  private static final Id CUE = Id.adapt("chronos/held_bleed");
  private static final Id RELEASE_CUE = Id.adapt("chronos/held_bleed_release");

  private static final Id MAGIC = Id.minecraft("magic");

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this, null);
  private final Map<UUID, Paused> paused = new ConcurrentHashMap<>();
  private final ThreadLocal<Boolean> releasing = ThreadLocal.withInitial(() -> false);

  public HeldBleed(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(ChronosStasisField.ID, SwordsBloodyBlade.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().releaseMultiplierByLevel, level), 2) + "x", 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (releasing.get() || !MAGIC.equals(e.damageType()) || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Paused held = paused.get(target.uuid());
    if (held != null && fields.pinning(player.uuid(), target) == null) {
      release(held);
      return;
    }
    if (fields.any() && bleeds(player) && getActiveLevel(player) > 0 && fields.pinning(player.uuid(), target) != null) {
      fire(player, target, target.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    StasisKit.Field field = target == null ? null : fields.pinning(use.player().uuid(), target);
    if (e == null || field == null) {
      return Outcome.MISSED;
    }
    double multiplier = byLevel(getConfig().releaseMultiplierByLevel, use.level());
    Paused held = paused.computeIfAbsent(target.uuid(), (UUID unused) -> {
      Paused fresh = new Paused(use.player(), target, multiplier);
      field.onEnd(() -> release(fresh));
      return fresh;
    });
    held.add(e.damage());
    held.show(field);
    e.setCancelled(true);
    return Outcome.MISSED;
  }

  /** Whether the player's sword bleeds: Bloody Blade, or Witherblade lending it its level once fused. */
  private static boolean bleeds(PlayerRef player) {
    SwordsBloodyBlade blade = PairAbility.owned(SwordsBloodyBlade.ID, SwordsBloodyBlade.class);
    return blade != null && Mutations.level(blade, (Adaptation<?> held) -> held.getActiveLevel(player)) > 0;
  }

  private void release(Paused held) {
    if (!paused.remove(held.target.uuid(), held)) {
      return;
    }
    held.drop();
    LivingRef target = held.target;
    double damage = held.total() * held.multiplier;
    if (damage <= 0D || !target.isValid() || target.isDead() || !held.player.isOnline()) {
      return;
    }
    releasing.set(true);
    try {
      target.damage(damage, MAGIC, held.player);
    } finally {
      releasing.set(false);
    }
    double hung = target.height() * 0.8D - 1D;
    FxArgs drops = FxArgs.builder().number("count", Math.max(1, held.pulses())).number("height", hung)
        .number("mid", hung * 0.5D).build();
    cue(target.location().add(0D, 1D, 0D), new FxCue(RELEASE_CUE, drops), FxPriority.COMBAT, FxKind.AESTHETIC,
        held.player, (FxEmitter cueFx) -> cueFx
        .burst(Particles.DAMAGE_INDICATOR, 8, 0.4D));
  }

  /** Bleed held back on one pinned mob. */
  private static final class Paused {
    private final PlayerRef player;
    private final LivingRef target;
    private final double multiplier;
    private double total;

    private Paused(PlayerRef player, LivingRef target, double multiplier) {
      this.player = player;
      this.target = target;
      this.multiplier = multiplier;
    }

    private Anchor drops;
    private int pulses;

    private synchronized void add(double damage) {
      total += Math.max(0D, damage);
      pulses++;
    }

    /** One more frozen droplet hangs on an anchor beside the mob, where anchors are real. */
    private synchronized void show(StasisKit.Field field) {
      FxArgs args = FxArgs.builder().number("count", pulses).number("radius", 0.4D).build();
      if (drops != null && drops.active()) {
        drops.update(args);
        return;
      }
      if (AnchorPort.current().available()) {
        drops = AnchorPort.current().place(target.location().add(0.6D, target.height() * 0.8D, 0D),
            new AnchorSpec(CUE, target.uuid().toString(), new FxCue(CUE, args), Math.max(1, field.ticks()), false))
            .orElse(null);
      }
    }

    private synchronized void drop() {
      if (drops != null) {
        drops.remove();
        drops = null;
      }
    }

    private synchronized int pulses() {
      return pulses;
    }

    private synchronized double total() {
      return total;
    }
  }

  @ConfigDescription("Bleed on a mob pinned in your stasis field waits, then lands at once when the field ends.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Multiplier on the held bleed when it lands at levels 1, 2 and 3.", impact = "Higher values make the release hit harder.")
    double[] releaseMultiplierByLevel = {1.15D, 1.35D, 1.65D};
  }
}
