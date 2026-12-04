package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.world.LightningStrikeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne leading Chronos, second ability: Storm Strike's lightning holds what it hits in place for a moment. */
public final class FrozenBolt extends PairAbility<FrozenBolt.Config> {
  private final StormWatch storms = new StormWatch();

  public FrozenBolt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blue_ice"));
    requires(SeaborneStormStrike.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50L, 1), 1);
  }

  @Handle(priority = EventPriority.LOWEST, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    storms.hit(e);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(LightningStrikeEvent e) {
    StormWatch.Hit hit = storms.struck(e);
    if (hit != null && hit.target() instanceof MobRef && getActiveLevel(hit.attacker()) > 0) {
      fire(hit.attacker(), hit.target(), hit.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof MobRef mob) || !mob.hasAi()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().holdTicksByLevel, use.level());
    if (TimePort.current().entitiesAvailable() && TimePort.current().scale(mob, 0D, ticks)) {
      SeaborneKit.layer(mob, SeaborneDeclarations.Layers.FROST, 0, ticks);
      cue(mob.location().add(0D, mob.height() * 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.FROZEN_BOLT,
              FxArgs.builder().integer("ticks", ticks).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
          (FxEmitter fx) -> ElementLooks.spikesRig(this, mob.location(), ElementLooks.Spike.ICE, 0.8D, 1.2D, false, 16,
              FxKind.AESTHETIC, use.player()));
      return Outcome.INSTANT;
    }
    TemporalFreezeRegistry.Lease lease = TemporalFreezeRegistry.acquire(mob);
    AdaptApi.scheduler().runEntity(mob, () -> {
      mob.setAi(false);
      mob.setGravity(false);
      mob.setVelocity(Vec3.ZERO);
    });
    AdaptApi.scheduler().runEntity(mob, () -> TemporalFreezeRegistry.release(mob, lease, Vec3.ZERO), ticks,
        () -> TemporalFreezeRegistry.forget(mob.uuid()));
    cue(mob.location().add(0D, mob.height() * 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.FROST_LOCK, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> {
      ElementLooks.spikesRig(this, mob.location(), ElementLooks.Spike.ICE, 0.85D, 1.4D, true, 16, FxKind.AESTHETIC, use.player());
      fallback.sound(Sounds.BLOCK_GLASS_PLACE, 0.6F, 0.6F);
    });

    return Outcome.INSTANT;
  }

  @ConfigDescription("Storm Strike's lightning holds the mob it hits in a small Stasis Field, hanging in place for your next throw.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the struck mob is held at levels 1, 2 and 3.", impact = "Higher values hold mobs longer.")
    int[] holdTicksByLevel = {40, 60, 80};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
