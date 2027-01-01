package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.swords.SwordsKit;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agility leading Swords, first ability: launching off a wall toward a creature arms your next sword swing within a
 * second as a cyclone cut at any height with extra reach, and from level 2 a hit gives back a mid-air charge.
 */
public final class WallSpringCut extends PairAbility<WallSpringCut.Config> {
  private static final Id CUE_CUT = Id.adapt("agility/wall_spring_cut");
  private static final Id CUE_REACH = Id.adapt("agility/reach_arc");
  private static final String SLOT = "wall-spring-cut";
  private Subscription releases = Subscription.NONE;
  private final Set<UUID> sweeping = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> armedAt = playerState();

  public WallSpringCut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
    needs(PlatformNeed.attribute(Attributes.ENTITY_INTERACTION_RANGE));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().refillsByLevel, level)), 2);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 1), 3);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 4);
    statLore(v, Format.duration(getConfig().protectMillis, 1), 5);
  }

  @Override
  protected void onRuntimeActivated() {
    releases = AgilityMoves.onMove((PlayerRef player, AgilityMoves.MoveKind move) -> {
      if (getActiveLevel(player) <= 0 || !ItemKinds.isSword(player.inventory().mainHand())) {
        return;
      }
      if (move == AgilityMoves.MoveKind.WALL_JUMP) {
        onWallKick(player);
      }
      TempestFlow flow = SwordsKit.tempestFlow(player);
      if (flow != null) {
        flow.add(player);
        flow.protect(player.uuid(), System.currentTimeMillis() + getConfig().protectMillis);
      }
    });
  }

  @Override
  public void unregister() {
    releases.cancel();
    super.unregister();
  }

  private void onWallKick(PlayerRef player) {
    if (!ItemKinds.isSword(player.inventory().mainHand()) || !facingCreature(player)) {
      return;
    }
    int level = getActiveLevel(player);
    armedAt.put(player.uuid(), AgilityMoves.now());
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.ENTITY_INTERACTION_RANGE,
        byLevel(getConfig().reachByLevel, level), AttributeOperation.ADD_VALUE, getConfig().windowTicks);
    cue(player.eyeLocation(), new FxCue(CUE_REACH, AgilityMoves.args(this).number("radius", 3D + byLevel(getConfig().reachByLevel, level))
        .number("yaw", player.location().yaw()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> { });
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || e.damage() <= 0D || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target) || sweeping.contains(player.uuid())
        || !ItemKinds.isSword(player.inventory().mainHand()) || getActiveDamageLevel(player, target) <= 0) {
      return;
    }
    Long at = armedAt.remove(player.uuid());
    boolean kicked = at != null && AgilityMoves.now() - at <= getConfig().windowTicks;
    int cap = SwordsKit.flowCap(player);
    if (kicked || cap > 0 && SwordsKit.flowStacks(player) >= cap) {
      fire(player, target, target.location(), false, new Cut(e, kicked));
    }
  }

  private record Cut(EntityDamageByEntityEvent hit, boolean kicked) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Cut cut = context(Cut.class);
    PlayerRef player = use.player();
    if (cut == null || !sweeping.add(player.uuid())) {
      return Outcome.MISSED;
    }
    EntityDamageByEntityEvent e = cut.hit;
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    double sweep = e.damage() * byLevel(getConfig().shareByLevel, use.level());
    int struck = 0;
    try {
      for (EntityRef nearby : e.entity().nearbyEntities(radius, 1.5D, radius)) {
        if (nearby instanceof MobRef living && !nearby.uuid().equals(e.entity().uuid())
            && !TargetRules.claimed(living) && TargetRules.harmable(this, player, living)
            && e.entity().location().distance(living.location()) <= radius && player.hasLineOfSight(living)
            && getActiveDamageLevel(player, living) > 0) {
          living.damage(sweep, player);
          if (++struck >= getConfig().victimCap) {
            break;
          }
        }
      }
    } finally {
      sweeping.remove(player.uuid());
    }
    if (cut.kicked && byLevel(getConfig().refillsByLevel, use.level()) > 0) {
      AgilityMoves.refundAirCharges(player, byLevel(getConfig().refillsByLevel, use.level()));
    }
    if (!cut.kicked && struck == 0) {
      return Outcome.MISSED;
    }
    cue(e.entity().location(), AgilityMoves.cue(CUE_CUT, this), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      MotionRigs.sweep(this, e.entity().location().add(0D, 1D, 0D), player.location().direction(), Math.max(1.2D, radius), 140D,
          Rgb.of(0xFFFFFF), 8, FxKind.AESTHETIC, player);
      fx.sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.8F, 1.2F);
    });
    return Outcome.INSTANT;
  }

  private boolean facingCreature(PlayerRef player) {
    Vec3 look = player.location().direction().withY(0D);
    if (look.lengthSquared() <= 1.0E-4D) {
      return false;
    }
    look = look.normalize();
    double range = getConfig().aimRange;
    for (EntityRef nearby : player.nearbyEntities(range, range, range)) {
      if (nearby instanceof LivingRef && !(nearby instanceof PlayerRef)) {
        Vec3 toward = nearby.location().position().subtract(player.location().position()).withY(0D);
        if (toward.lengthSquared() > 1.0E-4D && toward.normalize().dot(look) >= getConfig().aimCos) {
          return true;
        }
      }
    }
    return false;
  }

  @ConfigDescription("Agility moves build and guard Tempest Flow. A full flow or a wall jump gives the sword a sweeping cut.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra reach of the armed swing at levels 1, 2 and 3, in blocks.", impact = "Higher values hit from farther.")
    double[] reachByLevel = {0.5D, 1D, 1.5D};
    @ConfigDoc(value = "Mid-air charges a cut gives back at levels 1, 2 and 3.", impact = "Higher values keep a wall chain going.")
    int[] refillsByLevel = {0, 1, 1};
    @ConfigDoc(value = "Ticks after the launch the swing stays armed.", impact = "Higher values give more time to land it.")
    long windowTicks = 20L;
    @ConfigDoc(value = "Share of sword damage dealt to nearby creatures.", impact = "Higher values cut harder.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Radius of a sweeping cut in blocks.", impact = "Higher values cut wider.")
    double[] radiusByLevel = {2.5D, 3D, 3.5D};
    @ConfigDoc(value = "Time each move keeps a hit from breaking flow in milliseconds.", impact = "Higher values make a chain easier to hold.")
    long protectMillis = 1_000L;
    @ConfigDoc(value = "Maximum additional creatures per cut.", impact = "Higher values hit more of a crowd.")
    int victimCap = 8;
    @ConfigDoc(value = "Farthest a creature can be for the launch to count as toward it, in blocks.", impact = "Higher values arm from farther away.")
    double aimRange = 8D;
    @ConfigDoc(value = "Cosine of the widest angle between your look and the creature.", impact = "Lower values accept looser aim.")
    double aimCos = 0.7D;
  }
}
