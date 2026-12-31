package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedHeartseeker;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Trueflight;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;

/**
 * Swords leading Ranged, first ability: a sword hit locks the creature as Heartseeker's target, which Trueflight
 * carries on a mutated line, so your next arrows seek it without drawing on it first.
 */
public final class MarkedCut extends PairAbility<MarkedCut.Config> {
  private static final Rgb LOCK_RED = new Rgb(255, 30, 60);

  private final Map<UUID, Mark> marks = new ConcurrentHashMap<>();

  public MarkedCut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tipped_arrow"));
    requires(RangedHeartseeker.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lockMillisByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || getActiveLevel(combat.attacker()) <= 0 || trueflight(combat.attacker()) == null) {
      return;
    }
    fire(combat.attacker(), combat.target(), combat.target().location(), false);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof PlayerRef player)) {
      return;
    }
    Mark mark = marks.get(player.uuid());
    long now = System.currentTimeMillis();
    if (mark == null) {
      return;
    }
    if (mark.until() < now || !mark.target().isValid() || mark.target().isDead()) {
      marks.remove(player.uuid(), mark);
      return;
    }
    Trueflight trueflight = trueflight(player);
    if (trueflight == null) {
      return;
    }
    Trueflight.Lock drawn = trueflight.locks.get(player.uuid());
    if (drawn == null || drawn.expiresAt() <= now) {
      trueflight.locks.put(player.uuid(), new Trueflight.Lock(player, mark.target(), mark.until()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    marks.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    long millis = byLevel(getConfig().lockMillisByLevel, use.level());
    marks.put(use.player().uuid(), new Mark(target, System.currentTimeMillis() + millis));
    if (!FidelityKit.outline("adapt:swords/marked_cut", use.player(), target, LOCK_RED, (int) Math.max(1L, millis / 50L))) {
      GearRigs.halo(this, target.location().add(0D, target.height() * 0.5D, 0D), Vec3.UP, 1.1D, 0.7D,
          GearRigs.glass(LOCK_RED), 10, FxKind.FUNCTIONAL, use.player(), GearRigs.EVERYONE);
    }
    int ticks = (int) Math.max(1L, millis / 50L);
    return Outcome.lasting(target, ticks);
  }

  /** Trueflight when the player's Heartseeker works through it, else null. */
  private static @Nullable Trueflight trueflight(PlayerRef player) {
    Trueflight trueflight = PairAbility.owned(Trueflight.ID, Trueflight.class);
    return trueflight == null || !trueflight.isEnabled() || SwordsKit.level(player, RangedHeartseeker.ID) <= 0
        ? null : trueflight;
  }

  private record Mark(LivingRef target, long until) {
  }

  @ConfigDescription("A sword hit locks the creature as Heartseeker's target for your next arrows.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the sword lock lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to switch to the bow.")
    long[] lockMillisByLevel = {6000L, 9000L, 12_000L};

    public Config() {
      cooldownMillisByLevel = new long[]{9000L, 7000L, 5000L};
    }
  }
}
