package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Rift, third ability: while your shield is raised, endermen and shulkers near you cannot teleport,
 * and other players' ender pearls and chorus fruit landing near you fail. Only teleport events are cancelled; nobody
 * is ever moved, and command, plugin and portal teleports pass.
 */
public final class Interdiction extends PairAbility<Interdiction.Config> {
  private static final Set<Id> BLINKERS = Set.of(Id.minecraft("enderman"), Id.minecraft("shulker"));
  private static final Set<TeleportCause> HELD_CAUSES = Set.of(TeleportCause.ENDER_PEARL, TeleportCause.CHORUS_FRUIT);

  private final Map<UUID, Field> fields = new ConcurrentHashMap<>();

  public Interdiction(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crying_obsidian"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  @ReceiveCancelledEvents
  public void raised(PlayerInteractEvent e) {
    ItemRef item = e.item();
    PlayerRef p = e.player();
    if (e.startsItemUse() && item != null && BlockingShields.isShield(item) && getActiveLevel(p) > 0) {
      open(p);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTeleportEvent e) {
    EntityRef entity = e.entity();
    if (e.isCancelled() || entity instanceof PlayerRef || !BLINKERS.contains(entity.type())) {
      return;
    }
    PlayerRef holder = holderNear(null, e.from());
    if (holder == null) {
      holder = holderNear(null, e.to());
    }
    if (holder != null) {
      fire(holder, entity, e.from(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerTeleportEvent e) {
    if (e.isCancelled() || !HELD_CAUSES.contains(e.cause())) {
      return;
    }
    PlayerRef holder = holderNear(e.player(), e.to());
    if (holder != null) {
      fire(holder, e.player(), e.to(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    CancellableEvent teleport = context(CancellableEvent.class);
    Loc at = use.at();
    if (teleport == null || at == null) {
      return Outcome.MISSED;
    }
    teleport.setCancelled(true);
    failed(use.player(), at, use.target() == null ? getConfig().fallbackHeight : use.target().height());
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    close(e.player().uuid());
  }

  /** A raised holder, other than {@code mover}, whose field covers {@code at}, or null. */
  @Nullable PlayerRef holderNear(@Nullable PlayerRef mover, Loc at) {
    for (PlayerRef holder : at.world().players()) {
      if ((mover != null && mover.uuid().equals(holder.uuid())) || !guarding(holder) || !holder.location().sameWorld(at)) {
        continue;
      }
      double radius = radius(holder);
      if (holder.location().distanceSquared(at) <= radius * radius) {
        return holder;
      }
    }
    return null;
  }

  private boolean guarding(PlayerRef p) {
    return p.isValid() && p.isBlocking() && BlockingShields.held(this, p) && getActiveLevel(p) > 0;
  }

  private double radius(PlayerRef p) {
    return byLevel(getConfig().radiusByLevel, getActiveLevel(p));
  }

  private void open(PlayerRef p) {
    fields.computeIfAbsent(p.uuid(), (UUID id) -> {
      FxAttach ring = Fx.attachForClients(this, p, new FxCue(BlockingDeclarations.CUE_INTERDICTION,
          FxArgs.builder().number("radius", radius(p)).build()), FxKind.FUNCTIONAL, p);
      long period = getConfig().ringPeriodTicks;
      TaskHandle task = AdaptApi.scheduler().repeatEntity(p, () -> tick(p), 1L, period, () -> close(id));
      return new Field(ring, task);
    });
  }

  private void tick(PlayerRef p) {
    boolean raised = p.isBlocking() || BlockingShields.isShield(p.activeItem());
    if (!p.isValid() || getActiveLevel(p) <= 0 || !raised) {
      close(p.uuid());
      return;
    }
    if (p.isBlocking()) {
      plainRing(p);
    }
  }

  /** The ring for viewers without cues: the holder and the players standing inside it. */
  private void plainRing(PlayerRef p) {
    double radius = radius(p);
    Loc feet = p.location().add(0D, getConfig().ringLift, 0D);
    int points = (int) Math.ceil(radius * getConfig().ringPointsPerBlock);
    List<PlayerRef> audience = feet.world().players();
    for (PlayerRef viewer : audience) {
      boolean inside = viewer.uuid().equals(p.uuid())
          || (viewer.location().sameWorld(feet) && viewer.location().distanceSquared(feet) <= radius * radius);
      if (inside && DisplayRig.fallbackViewer(viewer)) {
        Fx.now(this, feet, FxPriority.TRAIL, FxKind.FUNCTIONAL, p).only(viewer)
            .dustRing(SkillMaterial.RIFT_VIOLET, radius, points, 0.6F);
      }
    }
  }

  private void close(UUID holder) {
    Field field = fields.remove(holder);
    if (field != null) {
      field.ring().end();
      field.task().cancel();
    }
  }

  private void failed(PlayerRef holder, Loc at, double tall) {
    GuardFx.cue(this, at, BlockingDeclarations.CUE_INTERDICTION, FxArgs.builder().flag("fail", true).number("tall", tall).build(),
        FxPriority.COMBAT, FxKind.FUNCTIONAL, holder, (FxEmitter emitter) -> emitter
            .particle(Particles.REVERSE_PORTAL, 12, 0D, tall * 0.5D, 0D, 0.3D, 0.05D)
            .sound(Sounds.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.8F, 1.2F));
  }

  @Override
  public void unregister() {
    for (UUID holder : List.copyOf(fields.keySet())) {
      close(holder);
    }
    super.unregister();
  }

  private record Field(FxAttach ring, TaskHandle task) {
  }

  @ConfigDescription("While your shield is raised, endermen and shulkers near you cannot teleport, and ender pearls and chorus fruit landing near you fail.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around you where teleports fail at levels 1, 2 and 3.", impact = "Higher values hold a wider field.")
    double[] radiusByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "Ticks between redraws of the plain ring while you block.", impact = "Lower values draw a steadier ring at more particle cost.")
    long ringPeriodTicks = 10L;
    @ConfigDoc(value = "Ring particles per block of radius for viewers without cues.", impact = "Higher values draw a denser ring.")
    double ringPointsPerBlock = 4D;
    @ConfigDoc(value = "Blocks above your feet the plain ring is drawn.", impact = "Higher values lift the ring off the ground.")
    double ringLift = 0.1D;
    @ConfigDoc(value = "Height of the failed-teleport rift when the teleporter has no body height.", impact = "Higher values draw a taller rift.")
    double fallbackHeight = 1.8D;
  }
}
