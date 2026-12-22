package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.StoppedTime;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.StoppedTimeRig;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne leading Chronos, second ability: a thrown trident's hit holds the creature in a Stasis Field; wet, its neighbours too. */
public final class FrozenBolt extends PairAbility<FrozenBolt.Config> {
  /** Stands in for the vault shutter, which 1.20.1 lacks: a low struck bell as the lock closes. */
  private static final Id LOCK = Id.minecraft("block.bell.resonate");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public FrozenBolt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blue_ice"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50L, 1), 1);
    statLore(v, Format.f(getConfig().wetRadius, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || !(e.entity() instanceof LivingRef target) || e.damage() <= 0D || getActiveLevel(player) <= 0
        || !canDamageTarget(player, target)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    if (target instanceof PlayerRef rival) {
      rival.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerSlowTicks, getConfig().playerSlowAmplifier));
    } else if (!(target instanceof MobRef mob && hold(player, mob, level, true))) {
      return Outcome.MISSED;
    }
    if (SeaborneKit.wet(player)) {
      for (LivingRef near : SeaborneKit.around(player, target.location(), getConfig().wetRadius)) {
        if (near != target && near instanceof MobRef neighbour && near.has(EntityTrait.MONSTER) && canDamageTarget(player, near)
            && !TargetRules.isAlly(player, near)) {
          hold(player, neighbour, level, false);
        }
      }
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    return Outcome.INSTANT;
  }

  /** Holds {@code mob} for the level's time, halved for a boss; false for a mob with no AI or one already held. */
  private boolean hold(PlayerRef player, MobRef mob, int level, boolean primary) {
    if (!mob.hasAi() || TemporalFreezeRegistry.isFrozen(mob)) {
      return false;
    }
    boolean boss = mob.has(EntityTrait.BOSS) || TargetRules.isBoss(mob);
    int ticks = Math.max(1, (int) (byLevel(getConfig().holdTicksByLevel, level) * (boss ? getConfig().bossShare : 1D)));
    if (!(TimePort.current().entitiesAvailable() && TimePort.current().scale(mob, 0D, ticks))) {
      TemporalFreezeRegistry.Lease lease = TemporalFreezeRegistry.acquire(mob);
      AdaptApi.scheduler().runEntity(mob, () -> {
        mob.setAi(false);
        mob.setGravity(false);
        mob.setVelocity(Vec3.ZERO);
      });
      AdaptApi.scheduler().runEntity(mob, () -> TemporalFreezeRegistry.release(mob, lease, Vec3.ZERO), ticks,
          () -> TemporalFreezeRegistry.forget(mob.uuid()));
    }
    draw(mob, ticks, player, primary);
    return true;
  }

  /** Draws the Stasis lock round {@code mob} for {@code ticks}: the cue for mod clients, the shared rig for the rest. */
  private void draw(MobRef mob, int ticks, PlayerRef player, boolean primary) {
    double radius = mob.width() * 0.5D + 0.5D;
    Loc centre = mob.location().add(0D, mob.height() * 0.5D, 0D);
    Fx.cue(this, centre, new FxCue(SeaborneDeclarations.Cues.FROZEN_BOLT, FxArgs.builder().integer("ticks", ticks)
            .number("radius", radius).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          fx.particle(Particles.ELECTRIC_SPARK, 4, 0D, 0D, 0D, radius * 0.5D, 0.05D);
          if (primary) {
            fx.sound(LOCK, 0.4F, 1.4F);
          }
        });
    StoppedTimeRig rig = StoppedTimeRig.open(this, centre, radius, ticks + 2, StoppedTime.STASIS);
    if (rig != null) {
      int release = Math.max(StoppedTime.STASIS.lock(), ticks - StoppedTime.STASIS.release());
      if (!AdaptApi.scheduler().runEntity(mob, rig::release, release, rig::close)) {
        rig.close();
      }
    }
  }

  @ConfigDescription("A thrown trident's hit holds the creature in a small Stasis Field; while you are wet, hostile mobs around it are held too. Players are slowed instead.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the struck mob is held at levels 1, 2 and 3.", impact = "Higher values hold mobs longer.")
    int[] holdTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Radius in blocks round the struck mob in which hostile mobs are held too while you are wet.", impact = "Higher values freeze more of a crowd.")
    double wetRadius = 3D;
    @ConfigDoc(value = "Share of the hold a boss gets.", impact = "Lower values make bosses harder to pin.")
    double bossShare = 0.5D;
    @ConfigDoc(value = "Ticks a struck player is slowed.", impact = "Higher values slow players longer.")
    int playerSlowTicks = 30;
    @ConfigDoc(value = "Slowness amplifier on a struck player; 1 is Slowness II.", impact = "Higher values slow players harder.")
    int playerSlowAmplifier = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
