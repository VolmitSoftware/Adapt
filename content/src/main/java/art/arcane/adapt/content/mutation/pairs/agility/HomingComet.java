package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Kinetics, third ability: a Comet dive locks onto the nearest creature in a cone below and bends the
 * fall onto it, so the smash and Comet's shockwave land on the target and not beside it. Only the path bends; the
 * damage is Comet's and the mace's.
 */
public final class HomingComet extends PairAbility<HomingComet.Config> {
  private static final Id CUE = Id.adapt("agility/homing_comet");
  private final Map<UUID, Lock> locks = playerState();

  public HomingComet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("firework_star"));
    requires(Comet.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().coneByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().maxSteerPerTick, 2), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    Comet comet = PairAbility.owned(Comet.ID, Comet.class);
    if (level <= 0 || comet == null || player.isOnGround() || !ItemKinds.isMace(player.inventory().mainHand())
        || !comet.diving(player)) {
      locks.remove(player.uuid());
      return;
    }
    Lock lock = locks.get(player.uuid());
    if (lock == null) {
      LivingRef target = lockable(player, level);
      if (target != null) {
        fire(player, target, target.location(), false);
      }
      return;
    }
    steer(player, lock);
  }

  private @Nullable LivingRef lockable(PlayerRef player, int level) {
    Config c = getConfig();
    double cone = byLevel(c.coneByLevel, level);
    double reach = Math.max(c.playerCone, cone * c.searchDrop / c.dropUnit);
    Loc from = player.location();
    LivingRef best = null;
    double nearest = Double.MAX_VALUE;
    for (EntityRef nearby : player.nearbyEntities(reach, c.searchDrop, reach)) {
      if (!(nearby instanceof LivingRef living) || living.isDead() || !living.isValid()
          || player.uuid().equals(living.uuid()) || (!(living instanceof PlayerRef) && TargetRules.claimed(living))) {
        continue;
      }
      double drop = from.y() - living.location().y();
      double across = Math.hypot(living.location().x() - from.x(), living.location().z() - from.z());
      double allowed = living instanceof PlayerRef ? c.playerCone : cone * drop / c.dropUnit;
      double distance = living.location().distanceSquared(from);
      if (drop >= c.minDrop && across <= allowed && distance < nearest && getActiveDamageLevel(player, living) > 0
          && TargetRules.harmable(this, player, living)) {
        best = living;
        nearest = distance;
      }
    }
    return best;
  }

  private void steer(PlayerRef player, Lock lock) {
    EntityRef found = AdaptApi.platform().host().entity(lock.target);
    if (!(found instanceof LivingRef target) || target.isDead() || !target.isValid()) {
      return;
    }
    Config c = getConfig();
    Loc to = target.location();
    Vec3 from = player.location().position();
    double dx = to.x() - from.x();
    double dz = to.z() - from.z();
    double distance = Math.hypot(dx, dz);
    Vec3 now = player.velocity();
    if (distance > c.settleBlocks) {
      double step = Math.min(distance, c.maxSteerPerTick);
      MotionPush.velocity(player, new Vec3(dx / distance * step, now.y(), dz / distance * step));
    }
    if (target instanceof PlayerRef victim && !lock.warned && now.y() < 0D
        && (from.y() - to.y()) / -now.y() <= c.playerWarnTicks) {
      lock.warned = true;
      fx(victim.location(), FxPriority.COMBAT, FxKind.AESTHETIC, victim).only(victim)
          .particle(Particles.FIREWORK, 6, 0D, 2.6D, 0D, 0.15D, 0.02D)
          .sound(Sounds.ENTITY_PLAYER_LEVELUP, 0.5F, 0.6F);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    locks.put(player.uuid(), new Lock(target.uuid()));
    Loc from = player.location();
    Loc to = target.location();
    addStat(player, "agility.homing-comet.locks", 1);
    cue(from, new FxCue(CUE, FxArgs.builder().number("dx", to.x() - from.x()).number("dy", to.y() - from.y())
        .number("dz", to.z() - from.z()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.FIREWORK, 6, 0D, 1D, 0D, 0.3D, 0.02D)
            .sound(Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.4F, 1.6F));
    return Outcome.QUIET;
  }

  /** The creature one dive is locked onto and whether a player target was warned. */
  private static final class Lock {
    private final UUID target;
    private boolean warned;

    private Lock(UUID target) {
      this.target = target;
    }
  }

  @ConfigDescription("A Comet dive locks onto the nearest creature below and bends the fall onto it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks sideways the cone reaches per 10 blocks of drop at levels 1, 2 and 3.", impact = "Higher values lock onto creatures farther off to the side.")
    double[] coneByLevel = {3D, 5D, 7D};
    @ConfigDoc(value = "Blocks sideways the cone reaches around a player target, whatever the drop.", impact = "Higher values lock onto players more easily.")
    double playerCone = 2D;
    @ConfigDoc(value = "Most horizontal speed the steering adds each tick, in blocks per tick.", impact = "Higher values bend the fall harder, so fewer targets escape.")
    double maxSteerPerTick = 0.25D;
    @ConfigDoc(value = "Ticks before impact that a locked player is warned.", impact = "Higher values give the target more time to react.")
    int playerWarnTicks = 10;
    @ConfigDoc(value = "Blocks of drop the cone is measured per, the drop that gives the full cone width.", impact = "Higher values narrow the cone at a given drop.")
    double dropUnit = 10D;
    @ConfigDoc(value = "Deepest drop below you a creature is looked for, in blocks.", impact = "Higher values lock onto creatures farther down.")
    double searchDrop = 40D;
    @ConfigDoc(value = "Least drop below you for a creature to be locked, in blocks.", impact = "Higher values ignore creatures near your own height.")
    double minDrop = 1D;
    @ConfigDoc(value = "Sideways distance under which the steering stops, in blocks.", impact = "Higher values stop steering earlier.")
    double settleBlocks = 0.05D;
  }
}
