package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedGrab;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Unarmed, second ability: a Second Chance rewind takes the mob you hold back with you, or, on a rewind
 * you chose, the enemy you punched bare-handed just before. The death save only brings a held mob, so it never drags
 * your attacker to safety.
 */
public final class RecallGrip extends RecallKit<RecallGrip.Config> {
  private static final Id CUE = Id.adapt("chronos/recall_grip");

  private final Map<UUID, LivingRef> carried = new ConcurrentHashMap<>();
  private final Map<UUID, Punch> punches = new ConcurrentHashMap<>();

  public RecallGrip(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().sizeByLevel, level), 1), 1);
  }

  private record Punch(LivingRef target, long at) {
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target) || target instanceof PlayerRef || !target.has(EntityTrait.ENEMY)
        || ItemKinds.isItem(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    punches.put(player.uuid(), new Punch(target, System.currentTimeMillis()));
  }

  @Override
  protected void cast(PlayerRef player, Recall recall) {
    double size = byLevel(getConfig().sizeByLevel, getActiveLevel(player));
    Punch punch = punches.remove(player.uuid());
    HoldPort holds = HoldPort.current();
    if (holds.available()) {
      Hold hold = holds.of(player).orElse(null);
      if (hold != null && hold.target().isPresent()) {
        keepIfItFits(player, hold, size, recall);
        return;
      }
    }
    SeismicThrow grapple = owned(SeismicThrow.ID, SeismicThrow.class);
    UnarmedGrab.Grab grab = grapple == null ? null : grapple.grab.grabs.get(player.uuid());
    if (grab != null && System.currentTimeMillis() - grab.grabbedAtMillis <= grapple.grab.grabTimeoutMillis.getAsLong()) {
      LivingRef target = grab.target;
      if (target.isValid() && !target.isDead() && target.location().sameWorld(player.location()) && fitsSize(player, target, size)) {
        carried.put(player.uuid(), target);
        return;
      }
    }
    if (recall.deathSave() || punch == null || System.currentTimeMillis() - punch.at() > getConfig().punchMemoryMillis) {
      return;
    }
    LivingRef target = punch.target();
    if (fitsPunched(player, target, size, recall)) {
      carried.put(player.uuid(), target);
      departCue(player, target, recall);
    }
  }

  private static boolean fitsSize(PlayerRef player, LivingRef target, double size) {
    return target.height() <= player.height() * size && target.width() <= player.width() * size;
  }

  private boolean fitsPunched(PlayerRef player, LivingRef target, double size, Recall recall) {
    return target.isValid() && !target.isDead() && target.location().sameWorld(player.location())
        && fitsSize(player, target, size) && !target.has(EntityTrait.BOSS)
        && !isProtectedFriendlyOwned(player.uuid(), target) && !Minions.isMinion(target)
        && canPVE(player, target.location()) && canPVE(player, recall.mark());
  }

  /**
   * A real hold travels with its holder, so a mob that fits stays in the fist through the recall's one teleport; one
   * too big for the level is let go where it was.
   */
  private void keepIfItFits(PlayerRef player, Hold hold, double size, Recall recall) {
    if (!(hold.target().get() instanceof LivingRef target) || !fitsSize(player, target, size)) {
      hold.drop();
      return;
    }
    departCue(player, target, recall);
  }

  private void departCue(PlayerRef player, LivingRef target, Recall recall) {
    Loc held = target.location();
    FxArgs path = held.sameWorld(recall.mark()) ? ChronosCues.path(held, recall.mark()) : FxArgs.EMPTY;
    cue(target, new FxCue(CUE, path), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.REVERSE_PORTAL, 12, 0.3D, 0.5D, 0.3D, 0.05D, 0D));
  }

  @Override
  protected void arrived(PlayerRef player, Recall recall) {
    LivingRef target = carried.remove(player.uuid());
    if (target != null) {
      fire(player, target, player.location(), false, recall);
    }
  }

  @Override
  protected void forget(UUID player) {
    carried.remove(player);
    punches.remove(player);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (target == null || !target.isValid() || target.isDead()) {
      return Outcome.MISSED;
    }
    Loc at = player.location();
    Vec3 facing = at.direction().withY(0D);
    Loc front = facing.lengthSquared() > 1.0E-6D ? at.add(facing.normalize()) : at;
    Loc from = target.location();
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && !target.isDead()) {
        target.teleport(front, TeleportCause.PLUGIN);
      }
    });
    cue(from.add(0D, 0.8D, 0D), new FxCue(CUE, ChronosCues.path(from, front)), FxPriority.TRANSITION, FxKind.AESTHETIC,
        player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.REVERSE_PORTAL, 18, 0.3D, 0.5D, 0.3D, 0.05D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Second Chance rewind takes the mob you hold, or on a manual rewind the enemy you just punched, back with you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after a bare-hand hit on an enemy a manual rewind still takes it along, in milliseconds.", impact = "Higher values let older hits count.")
    long punchMemoryMillis = 3_000L;
    @ConfigDoc(value = "Largest mob that comes along, as a multiple of your height and width, at levels 1, 2 and 3.", impact = "Higher values let bigger mobs ride the recall.")
    double[] sizeByLevel = {1D, 1.5D, 2D};
  }
}
