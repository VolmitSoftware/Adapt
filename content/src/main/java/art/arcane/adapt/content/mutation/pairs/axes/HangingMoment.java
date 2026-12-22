package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Chronos, first ability: a thrown axe's impact launches the creatures around it and stops each at the top
 * of its arc, hanging with gravity off. The owner's hits on a hanging creature land harder.
 */
public final class HangingMoment extends PairAbility<HangingMoment.Config> {
  private static final Id MODDED_HIT = Id.adapt("axes/pair/hanging_moment");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final double GRAVITY = 0.08D;
  private static final double DRAG = 0.98D;
  private static final int SIMULATED_TICKS = 40;
  private final Map<UUID, Hang> hanging = new ConcurrentHashMap<>();

  public HangingMoment(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("daylight_detector"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(MODDED_HIT, this::impact);
  }

  @Override
  public void unregister() {
    for (Map.Entry<UUID, Hang> entry : hanging.entrySet()) {
      Hang hang = entry.getValue();
      if (hanging.remove(entry.getKey(), hang)) {
        TemporalFreezeRegistry.release(hang.target(), hang.lease(), Vec3.ZERO);
      }
    }
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0) + " blocks", 1);
    statLore(v, Format.duration(byLevel(getConfig().hangMillisByLevel, level), 1), 2);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (getActiveLevel(player) > 0) {
      fire(player, null, impact.at(), false, impact);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Impact impact = context(AxesKit.Impact.class);
    PlayerRef player = use.player();
    if (impact == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    List<LivingRef> creatures = new ArrayList<>();
    List<LivingRef> players = new ArrayList<>();
    for (LivingRef target : AxesKit.around(player, impact.at(), byLevel(getConfig().radiusByLevel, level))) {
      if (target instanceof PlayerRef) {
        if (TargetRules.harmable(this, player, target)) {
          players.add(target);
        }
      } else if (canDamageTarget(player, target) && !TargetRules.claimed(target)
          && !TargetRules.isBoss(target, getConfig().bossMaxHealth) && !hanging.containsKey(target.uuid())) {
        creatures.add(target);
      }
    }
    if (creatures.isEmpty() && players.isEmpty()) {
      return Outcome.MISSED;
    }
    int hold = (int) (byLevel(getConfig().hangMillisByLevel, level) / 50L);
    double speed = launchSpeed(getConfig().launchHeight);
    int apex = Math.min(getConfig().apexTicks, ticksToApex(speed));
    boolean lead = true;
    for (LivingRef target : creatures) {
      target.setVelocity(new Vec3(0D, speed, 0D));
      boolean first = lead;
      lead = false;
      if (!AdaptApi.scheduler().runEntity(target, () -> hang(player, target, level, hold, first), apex)) {
        target.setVelocity(Vec3.ZERO);
      }
    }
    for (LivingRef target : players) {
      target.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerSlowTicks, getConfig().playerSlowAmplifier));
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  private void hang(PlayerRef player, LivingRef target, int level, int hold, boolean lead) {
    if (!target.isValid() || target.isDead() || hanging.containsKey(target.uuid())) {
      return;
    }
    TemporalFreezeRegistry.Lease lease = TemporalFreezeRegistry.acquire(target);
    TemporalFreezeRegistry.stamp(target, lease);
    target.setGravity(false);
    target.setVelocity(Vec3.ZERO);
    Hang hang = new Hang(target, player.uuid(), level, lease);
    hanging.put(target.uuid(), hang);
    Loc middle = target.location().add(0D, target.height() * 0.5D, 0D);
    AxesKit.cue(this, target, AxesDeclarations.CUE_CLOCK_RING, FxArgs.builder().integer("ticks", hold).flag("lead", lead).build(),
        FxPriority.COMBAT, player, () -> {
          GearRigs.clock(this, middle, 0.7D, Math.max(10, hold), FxKind.AESTHETIC, player, GearRigs.EVERYONE);
          if (lead) {
            AxesKit.plainSound(this, middle, player, Sounds.BLOCK_BELL_RESONATE, 0.6F, 1.6F);
          }
        });
    AdaptApi.scheduler().runEntity(target, () -> end(target.uuid(), hang), hold, () -> end(target.uuid(), hang));
  }

  private void end(UUID id, Hang hang) {
    if (hanging.remove(id, hang)) {
      TemporalFreezeRegistry.release(hang.target(), hang.lease(), Vec3.ZERO);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Hang hang = hanging.get(e.entity().uuid());
    if (hang == null || e.isCancelled() || !(e.causingEntity() instanceof PlayerRef player)
        || !player.uuid().equals(hang.owner()) || getActiveLevel(player) <= 0) {
      return;
    }
    e.setDamage(e.damage() * (1D + byLevel(getConfig().bonusByLevel, hang.level())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    Hang hang = hanging.get(e.entity().uuid());
    if (hang != null) {
      end(e.entity().uuid(), hang);
    }
  }

  /** A creature in a chunk that unloads mid-hang gets its gravity back; one saved still marked gets it as it loads. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    if (e.phase() == ChunkEntitiesEvent.Phase.UNLOAD) {
      for (EntityRef entity : e.entities()) {
        Hang hang = hanging.get(entity.uuid());
        if (hang != null) {
          end(entity.uuid(), hang);
        }
      }
      return;
    }
    TemporalFreezeRegistry.thaw(e);
  }

  /** The upward speed that carries a creature {@code height} blocks up under vanilla gravity and drag. */
  static double launchSpeed(double height) {
    double low = 0D;
    double high = 4D;
    for (int i = 0; i < 40; i++) {
      double mid = (low + high) / 2D;
      if (rise(mid) < height) {
        low = mid;
      } else {
        high = mid;
      }
    }
    return high;
  }

  private static double rise(double speed) {
    double y = 0D;
    double v = speed;
    for (int tick = 0; tick < SIMULATED_TICKS && v > 0D; tick++) {
      y += v;
      v = (v - GRAVITY) * DRAG;
    }
    return y;
  }

  private static int ticksToApex(double speed) {
    double v = speed;
    int ticks = 0;
    while (v > 0D && ticks < SIMULATED_TICKS) {
      v = (v - GRAVITY) * DRAG;
      ticks++;
    }
    return Math.max(1, ticks);
  }

  private record Hang(LivingRef target, UUID owner, int level, TemporalFreezeRegistry.Lease lease) {
  }

  @ConfigDescription("A thrown axe's impact launches creatures around it and stops them at the top of the arc.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around the impact whose creatures are launched, at levels 1, 2 and 3.", impact = "Higher values catch more of a group.")
    double[] radiusByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Blocks a creature is thrown up before it hangs.", impact = "Higher values lift the group higher before it stops.")
    double launchHeight = 2.5D;
    @ConfigDoc(value = "Most ticks to wait for the top of the arc before the hang starts.", impact = "Lower values stop a creature earlier on the way up.")
    int apexTicks = 8;
    @ConfigDoc(value = "How long launched creatures hang at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to strike.")
    long[] hangMillisByLevel = {1_500L, 2_000L, 2_500L};
    @ConfigDoc(value = "Extra damage your hits deal to a hanging creature at levels 1, 2 and 3, as a fraction.", impact = "Higher values reward cutting down hanging creatures.")
    double[] bonusByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Maximum health above which a creature counts as a boss and is never launched.", impact = "Lower values spare more strong creatures.")
    double bossMaxHealth = 100D;
    @ConfigDoc(value = "Slowness amplifier a player in the radius gets instead of hanging.", impact = "Higher values slow players harder.")
    int playerSlowAmplifier = 1;
    @ConfigDoc(value = "Ticks of the slowness a player in the radius gets.", impact = "Higher values slow players for longer.")
    int playerSlowTicks = 20;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
