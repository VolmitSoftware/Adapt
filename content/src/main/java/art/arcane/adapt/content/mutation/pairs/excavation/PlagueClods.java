package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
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
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading TragOul, second ability: clods carry rot. A clod poisons what it hits, and if that mob dies while
 * poisoned the rot jumps once to the nearest hostile, as Plague Bearer spreads it.
 */
public final class PlagueClods extends PairAbility<PlagueClods.Config> {
  private static final Id RED_CONCRETE = Id.minecraft("red_concrete");
  private static final Id CLOT = Id.minecraft("red_concrete_powder");
  private static final Id FALLING_DUST = Id.minecraft("falling_dust");
  /** Ticks the rot's clot takes to arc onto the next mob, and how high its arc rises. */
  static final int CLOT_FLIGHT = 8;
  static final double CLOT_LIFT = 0.6D;
  private static final int CLOT_LEGS = 4;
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

  private void clod(@Nullable Clods.Hit hit) {
    if (hit != null && getActiveLevel(hit.owner()) > 0) {
      fire(hit.owner(), hit.target(), hit.impact(), false, hit);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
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
    Loc from = jump.from().location().add(0D, 0.8D, 0D);
    Loc to = next.location().add(0D, 0.8D, 0D);
    ExcavationFidelity.cue(this, to, "plague_clot", FxArgs.builder().vector("from", from.position()).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> lob(use.player(), from, to));
    poison(use.player(), next, jump.ticks(), false);
    return Outcome.INSTANT;
  }

  private void poison(PlayerRef owner, LivingRef target, int ticks, boolean carries) {
    target.addEffect(EffectInstance.of(POISON, ticks, 0));
    if (carries && rotting.size() < MAX_TRACKED) {
      rotting.put(target.uuid(), new Rot(owner.uuid(), ticks, System.currentTimeMillis() + (ticks * 50L)));
    }
    ExcavationFidelity.cue(this, target.location().add(0D, 1D, 0D), "plague_seep", FxArgs.EMPTY, FxPriority.COMBAT,
        FxKind.AESTHETIC, owner, (FxEmitter fx) -> {
          BlockStateRef rot = AdaptApi.platform().host().items().blockState(RED_CONCRETE);
          if (rot != null) {
            fx.particle(new ParticleSpec(FALLING_DUST, new ParticleData.Block(rot)), 6, 0, 0, 0, 0.2D, 0D);
          }
        });
  }

  /**
   * For plain viewers: a clot of red powder lobbed in a short arc from {@code from} onto {@code to} over
   * {@link #CLOT_FLIGHT} ticks, squashing flat where it lands.
   */
  private void lob(PlayerRef owner, Loc from, Loc to) {
    DisplayRig rig = DisplayRig.open(this, from, 32D + from.distance(to), CLOT_FLIGHT + 6, FxKind.AESTHETIC, owner,
        DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    Vec3 path = to.position().subtract(from.position());
    BlockDisplayRef clot = rig.block(CLOT, clotPose(Vec3.ZERO, 0.15D, 0.15D), null);
    if (clot == null) {
      rig.close();
      return;
    }
    rig.reveal();
    int leg = CLOT_FLIGHT / CLOT_LEGS;
    for (int step = 1; step <= CLOT_LEGS; step++) {
      Vec3 at = clotAt(path, step * leg);
      rig.later((step - 1) * leg + 1, () -> rig.pose(clot, clotPose(at, 0.15D, 0.15D), leg));
    }
    rig.later(CLOT_FLIGHT + 1, () -> rig.pose(clot, clotPose(path, 0.4D, 0.03D), 2));
    rig.later(CLOT_FLIGHT + 5, rig::close);
  }

  /** Where the clot is {@code tick} ticks into its lob along {@code path}: on the line, raised by the arc. */
  static Vec3 clotAt(Vec3 path, int tick) {
    double t = Math.max(0D, Math.min(1D, tick / (double) CLOT_FLIGHT));
    return path.multiply(t).add(0D, CLOT_LIFT * 4D * t * (1D - t), 0D);
  }

  /** A clot centred on {@code at}, {@code width} across and {@code height} tall. */
  private static Transform clotPose(Vec3 at, double width, double height) {
    return new Transform(at.add(-width * 0.5D, -height * 0.5D, -width * 0.5D), Quat.IDENTITY,
        new Vec3(width, height, width), Quat.IDENTITY);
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
    int[] poisonTicksByLevel = {60, 90, 120};
    @ConfigDoc(value = "Blocks the poison looks for its next host when a poisoned mob dies.", impact = "Higher values spread farther.")
    double jumpRadius = 4D;
  }
}
