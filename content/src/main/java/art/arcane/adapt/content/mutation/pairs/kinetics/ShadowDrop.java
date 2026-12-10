package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthAssassinate;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** Kinetics leading Stealth, first ability: a smash on a mob that has not noticed you adds part of Assassinate's multiplier. */
public final class ShadowDrop extends PairAbility<ShadowDrop.Config> {
  private static final Id CUE_SHADOW = Id.adapt("kinetics/shadow_drop");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Rgb SHADOW = new Rgb(70, 40, 110);
  private static final long WINDOW_MILLIS = 1000L;
  private final Map<UUID, Drop> drops = playerState();
  private final Set<EntityDamageByEntityEvent> handled = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

  public ShadowDrop(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("black_wool"));
    requires(StealthAssassinate.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      return;
    }
    PlayerRef p = KineticsKit.smasher(e);
    LivingRef target = e.target();
    if (p != null && enabled(p, target)) {
      fire(p, target, target.location(), false);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p) || !ItemKinds.isMace(p.inventory().mainHand())) {
      return;
    }
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      if (!e.isCancelled() && e.damage() > 0D && MACE_SMASH.equals(e.damageType()) && e.entity() instanceof LivingRef target
          && enabled(p, target) && handled.add(e)) {
        fire(p, target, target.location(), false, e);
      }
      return;
    }
    Drop drop = drops.get(p.uuid());
    if (drop != null && drop.target().equals(e.entity().uuid()) && drops.remove(p.uuid(), drop)
        && !e.isCancelled() && System.currentTimeMillis() - drop.at() <= WINDOW_MILLIS) {
      e.setDamage(e.damage() * drop.multiplier());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    double multiplier = 1D + ((getConfig().assassinateMultiplier - 1D) * byLevel(getConfig().shareByLevel, use.level()));
    EntityDamageByEntityEvent damage = context(EntityDamageByEntityEvent.class);
    if (damage != null) {
      damage.setDamage(damage.damage() * multiplier);
    } else {
      drops.put(use.player().uuid(), new Drop(target.uuid(), multiplier, System.currentTimeMillis()));
    }
    KineticsKit.outline(this, use.player(), List.of(target), SHADOW, (int) (WINDOW_MILLIS / 50L));
    cue(target, KineticsKit.cue(CUE_SHADOW, this), FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player(), (FxEmitter fx) -> { });
    return Outcome.INSTANT;
  }

  private boolean enabled(PlayerRef p, LivingRef target) {
    return getActiveLevel(p) > 0 && unaware(p, target) && KineticsKit.learned(StealthAssassinate.ID, p) > 0;
  }

  private static boolean unaware(PlayerRef p, LivingRef target) {
    if (target instanceof PlayerRef) {
      return false;
    }
    return !(target instanceof MobRef mob) || mob.target() == null || !mob.target().uuid().equals(p.uuid());
  }

  private record Drop(UUID target, double multiplier, long at) {
  }

  @ConfigDescription("A mace smash on a mob that has not noticed you adds part of Assassinate's multiplier to the hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Assassinate's multiplier the smash adds at levels 1, 2 and 3.", impact = "Higher values make an unseen smash hit much harder.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Assassinate's damage multiplier this draws on; its first level by default.", impact = "Higher values make unseen smashes hit harder.")
    double assassinateMultiplier = 1.7D;
  }
}
