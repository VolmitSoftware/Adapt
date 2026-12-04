package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading TragOul, second ability: clods carry rot. A clod poisons what it hits, and if that mob dies while
 * poisoned the rot jumps once to the nearest hostile, as Plague Bearer spreads it.
 */
public final class PlagueClods extends PairAbility<PlagueClods.Config> {
  private static final Rgb PLAGUE = new Rgb(110, 190, 60);
  private static final Id POISON = Id.minecraft("poison");
  private static final int MAX_TRACKED = 4096;
  private final Map<UUID, Rot> rotting = new ConcurrentHashMap<>();

  private record Rot(UUID owner, int ticks, long until) {
  }

  private record Jump(LivingRef from, int ticks) {
  }

  public PlagueClods(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rotten_flesh"));
    requires(ExcavationClodHurler.ID);
    Clods.route(this, this::clod);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().poisonTicksByLevel, level) * 50D, 1), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    clod(Clods.of(e));
  }

  private void clod(@Nullable Clods.Hit hit) {
    if (hit != null && getActiveLevel(hit.owner()) > 0) {
      fire(hit.owner(), hit.target(), hit.impact(), false, hit);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityDeathEvent e) {
    Rot rot = rotting.remove(e.entity().uuid());
    if (rot == null || rot.until() < System.currentTimeMillis()) {
      return;
    }
    PlayerRef owner = e.killer() != null && e.killer().uuid().equals(rot.owner()) ? e.killer() : null;
    if (owner == null) {
      for (PlayerRef online : e.entity().world().players()) {
        if (online.uuid().equals(rot.owner())) {
          owner = online;
        }
      }
    }
    if (owner != null && getActiveLevel(owner) > 0) {
      fire(owner, e.entity(), e.entity().location(), false, new Jump(e.entity(), rot.ticks()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Clods.Hit hit = context(Clods.Hit.class);
    if (hit != null) {
      int ticks = byLevel(getConfig().poisonTicksByLevel, use.level());
      poison(use.player(), hit.target(), ticks, true);
      return Outcome.INSTANT;
    }
    Jump jump = context(Jump.class);
    if (jump == null) {
      return Outcome.MISSED;
    }
    LivingRef next = nearest(use.player(), jump.from());
    if (next == null) {
      return Outcome.MISSED;
    }
    ExcavationFidelity.line(getId().toString(), next.uuid().toString(), use.player(),
        jump.from().location().add(0D, 0.8D, 0D), next.location().add(0D, 0.8D, 0D), PLAGUE, 20);
    poison(use.player(), next, jump.ticks(), false);
    return Outcome.INSTANT;
  }

  private void poison(PlayerRef owner, LivingRef target, int ticks, boolean carries) {
    target.addEffect(EffectInstance.of(POISON, ticks, 0));
    if (carries && rotting.size() < MAX_TRACKED) {
      rotting.put(target.uuid(), new Rot(owner.uuid(), ticks, System.currentTimeMillis() + (ticks * 50L)));
    }
    ExcavationFidelity.cue(this, target.location().add(0D, 1D, 0D), "plague_seep", FxArgs.EMPTY, FxPriority.COMBAT,
        FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx.particle(Particles.ITEM_SLIME, 8, 0, 0.3D, 0, 0.3D, 0.02D));
  }

  private LivingRef nearest(PlayerRef owner, LivingRef from) {
    double radius = getConfig().jumpRadius;
    LivingRef best = null;
    double bestDistance = radius * radius;
    for (EntityRef entity : from.world().nearbyEntities(from.location().position(), radius, radius, radius)) {
      if (entity instanceof LivingRef living && !living.uuid().equals(from.uuid()) && Digging.hostile(living)
          && canDamageTarget(owner, living)) {
        double distance = living.location().distanceSquared(from.location());
        if (distance <= bestDistance) {
          best = living;
          bestDistance = distance;
        }
      }
    }
    return best;
  }

  @ConfigDescription("Clods poison what they hit, and the poison jumps to the nearest hostile if it dies.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Poison from a clod at levels 1, 2 and 3, in ticks.", impact = "Higher values poison longer.")
    int[] poisonTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Blocks the poison looks for its next host when a poisoned mob dies.", impact = "Higher values spread farther.")
    double jumpRadius = 4D;
  }
}
