package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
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
    if (e.isCancelled() || e.finalDamage() <= 0D || hunter == null || !(e.entity() instanceof LivingRef prey)
        || prey instanceof PlayerRef || getActiveLevel(hunter) <= 0 || TargetRules.claimed(prey)
        || TargetRules.isBoss(prey)) {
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

  /**
   * Runs before Instant Recall's clock clicks and takes the click when it pulls, so one click never also recalls you.
   * Sneak and right-click on a block stays Time Lord's restore.
   */
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    InteractAction action = e.action();
    if (action == InteractAction.PHYSICAL || RecallKit.clickTaken(e) || action == InteractAction.RIGHT_CLICK_BLOCK && player.isSneaking()
        || !RecallKit.holdsClock(player) || getActiveLevel(player) <= 0) {
      return;
    }
    StalkersTrail trail = owned(StalkersTrail.ID, StalkersTrail.class);
    EntityRef prey = trail == null ? null : trail.wounds.nearestPrey(player);
    if (prey instanceof LivingRef living && fire(player, living, prey.location(), false)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef prey = use.target();
    PlayerRef player = use.player();
    Wound wound = prey == null ? null : wounds.get(prey.uuid());
    double range = byLevel(getConfig().rangeByLevel, use.level());
    if (wound == null || !AdaptApi.scheduler().owns(prey) || wound.pulled() || !wound.hunter().equals(player.uuid())
        || System.currentTimeMillis() - wound.when() > KEEP_MILLIS || !prey.location().sameWorld(player.location())
        || prey.location().distanceSquared(player.location()) > range * range || !wound.at().sameWorld(prey.location())) {
      return Outcome.MISSED;
    }
    Loc from = prey.location().add(0D, prey.height() * 0.5D, 0D);
    if (!canInteract(player, wound.at()) || !SafeTeleport.moveEntity(this, player, prey, wound.at())) {
      return Outcome.MISSED;
    }
    wounds.put(prey.uuid(), new Wound(wound.hunter(), wound.at(), wound.when(), true));
    Loc to = wound.at().add(0D, prey.height() * 0.5D, 0D);
    MarkPort.current().clearViewerKey(ChronosFidelity.MARKS, "wound-" + prey.uuid(), player.uuid());
    cue(from, new FxCue(CUE, ChronosCues.path(from, to)), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> {
      ChronosCues.threadRig(this, from, to, player);
      ChronosCues.marksRig(this, wound.at(), FxKind.AESTHETIC, player, 0.9D, 0.5D);
    });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Use a clock to pull a fleeing creature on a live blood trail back to the site of its first wound. Each trail can be rewound once. At rank three the clock reaches 48 blocks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the trailed mob may be from you, in blocks, at levels 1, 2 and 3.", impact = "Higher values reach mobs that fled farther.")
    double[] rangeByLevel = {16D, 32D, 48D};

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 10_000L, 6_000L};
    }
  }
}
