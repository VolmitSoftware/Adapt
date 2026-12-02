package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ChronosDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Hunter, first ability: a clock click while one of your Stalker's Trail blood trails is live pulls that mob back to
 * where its trail began, the spot of your first hit on it, once per trail. Its health stays as it is.
 */
public final class BackToTheWound extends PairAbility<BackToTheWound.Config> {
  private static final Id CUE = Id.adapt("chronos/back_to_the_wound");

  private static final int MAX_WOUNDS = 128;
  private static final long KEEP_MILLIS = 30_000L;
  private final Map<UUID, Wound> wounds = new ConcurrentHashMap<>();
  private Subscription bound = Subscription.NONE;

  public BackToTheWound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  private record Wound(UUID hunter, Loc at, long when, boolean pulled) {
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef hunter = e.damager() instanceof PlayerRef direct ? direct
        : e.damager() instanceof ProjectileRef shot && shot.shooter() instanceof PlayerRef archer ? archer : null;
    if (hunter == null || !(e.entity() instanceof LivingRef prey) || prey instanceof PlayerRef || getActiveLevel(hunter) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Wound known = wounds.get(prey.uuid());
    if (known != null && known.hunter().equals(hunter.uuid()) && now - known.when() <= KEEP_MILLIS) {
      return;
    }
    if (wounds.size() >= MAX_WOUNDS) {
      wounds.values().removeIf((Wound wound) -> now - wound.when() > KEEP_MILLIS);
    }
    if (wounds.size() < MAX_WOUNDS) {
      wounds.put(prey.uuid(), new Wound(hunter.uuid(), prey.location(), now, false));
      double width = prey.width();
      ChronosFidelity.box(hunter, "wound-" + prey.uuid(), prey.location().add(-width / 2D, 0D, -width / 2D),
          new Vec3(width, prey.height(), width), ChronosFidelity.CHRONO, (int) (KEEP_MILLIS / 50L));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    wounds.remove(e.entity().uuid());
  }

  @Override
  protected void onRuntimeActivated() {
    bound = BindingRoute.on(this, ChronosDeclarations.RECALL, this::bound);
  }

  @Override
  public void unregister() {
    bound.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() == InteractAction.PHYSICAL || !BindingRoute.vanilla(player, ChronosDeclarations.RECALL)
        || !RecallKit.holdsClock(player)) {
      return;
    }
    pull(player);
  }

  private void bound(PlayerRef player) {
    pull(player);
  }

  private void pull(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    StalkersTrail trail = owned(StalkersTrail.ID, StalkersTrail.class);
    EntityRef prey = trail == null ? null : trail.wounds.nearestPrey(player);
    if (prey instanceof LivingRef living) {
      fire(player, living, prey.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef prey = use.target();
    PlayerRef player = use.player();
    Wound wound = prey == null ? null : wounds.get(prey.uuid());
    double range = byLevel(getConfig().rangeByLevel, use.level());
    if (wound == null || wound.pulled() || !wound.hunter().equals(player.uuid())
        || System.currentTimeMillis() - wound.when() > KEEP_MILLIS || !prey.location().sameWorld(player.location())
        || prey.location().distanceSquared(player.location()) > range * range || !wound.at().sameWorld(prey.location())) {
      return Outcome.MISSED;
    }
    wounds.put(prey.uuid(), new Wound(wound.hunter(), wound.at(), wound.when(), true));
    Loc from = prey.location().add(0D, prey.height() * 0.5D, 0D);
    Loc to = wound.at().add(0D, prey.height() * 0.5D, 0D);
    MarkPort.current().clearViewerKey(ChronosFidelity.MARKS, "wound-" + prey.uuid(), player.uuid());
    cue(from, new FxCue(CUE, ChronosCues.path(from, to)), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .line(Particles.REVERSE_PORTAL, to.x(), to.y(), to.z(), 12));
    AdaptApi.scheduler().runEntity(prey, () -> {
      if (prey.isValid() && !prey.isDead()) {
        prey.teleport(wound.at(), TeleportCause.PLUGIN);
      }
    });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A clock click pulls a mob with a live Stalker's Trail blood trail back to where you wounded it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the trailed mob may be from you, in blocks, at levels 1, 2 and 3.", impact = "Higher values reach mobs that fled farther.")
    double[] rangeByLevel = {16D, 24D, 32D};

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
