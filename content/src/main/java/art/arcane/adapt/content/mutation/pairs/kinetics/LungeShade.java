package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityLungeEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Kinetics leading Stealth, second ability: a spear lunge leaves a shadow where it started that the mobs you passed turn to. */
public final class LungeShade extends PairAbility<LungeShade.Config> {
  private static final Id CUE_SHADE = Id.adapt("kinetics/lunge_shade");
  private static final int MAX_FOOLED = 32;
  private final Map<UUID, Fooled> fooled = new ConcurrentHashMap<>();

  public LungeShade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gray_wool"));
    requires(StealthShadowDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().decoyTicksByLevel, level) * 50D, 0), 1);
  }

  @Override
  public void unregister() {
    fooled.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityLungeEvent e) {
    if (!e.isCancelled() && e.entity() instanceof PlayerRef p && getActiveLevel(p) > 0
        && KineticsKit.learned(StealthShadowDecoy.ID, p) > 0) {
      fire(p, null, p.location(), false, p.location());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    Fooled fool = fooled.isEmpty() ? null : fooled.get(e.entity().uuid());
    if (fool == null) {
      return;
    }
    if (System.currentTimeMillis() > fool.until()) {
      fooled.remove(e.entity().uuid());
    } else if (e.target() != null && e.target().uuid().equals(fool.player())) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc origin = context(Loc.class);
    PlayerRef p = use.player();
    if (origin == null) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().decoyTicksByLevel, use.level());
    long until = System.currentTimeMillis() + (ticks * 50L);
    int turned = 0;
    StealthShadowDecoy shadows = owned(StealthShadowDecoy.ID, StealthShadowDecoy.class);
    for (LivingRef living : KineticsKit.foes(this, p, origin, getConfig().radius, MAX_FOOLED)) {
      if (living instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(p.uuid())
          && fooled.size() < MAX_FOOLED) {
        fooled.put(mob.uuid(), new Fooled(p.uuid(), until));
        turned++;
      }
    }
    EntityRef body = shadows == null ? null : shadows.spawnDouble(this, p, origin, ticks, getConfig().radius,
        mob -> fooledBy(mob, p), 1);
    if (body != null) {
      return Outcome.lasting(p, ticks);
    }
    for (LivingRef living : KineticsKit.foes(this, p, origin, getConfig().radius, MAX_FOOLED)) {
      if (living instanceof MobRef mob && fooledBy(mob, p)) {
        AdaptApi.scheduler().runEntity(mob, () -> {
          if (mob.isValid()) {
            LoseTarget.dropOwned(mob);
            mob.pathTo(origin, 1D);
          }
        });
      }
    }
    cue(origin.add(0D, 1D, 0D), new FxCue(CUE_SHADE, KineticsKit.args(this).integer("ticks", ticks).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, fx -> fx.burst(Particles.SMOKE, 1, 0.08D));
    return turned > 0 ? Outcome.lasting(p, ticks) : Outcome.MISSED;
  }

  /** Whether {@code mob} is one this lunge of {@code player}'s turned back, still fooled. */
  private boolean fooledBy(MobRef mob, PlayerRef player) {
    Fooled fool = fooled.get(mob.uuid());
    return fool != null && fool.player().equals(player.uuid()) && System.currentTimeMillis() <= fool.until();
  }

  private record Fooled(UUID player, long until) {
  }

  @ConfigDescription("A spear lunge leaves a shadow where it started, so the mobs you lunged past turn back to the wrong spot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time the mobs chase the shadow at levels 1, 2 and 3, in ticks.", impact = "Higher values keep them fooled longer.")
    int[] decoyTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Reach of the shadow around where the lunge began, in blocks.", impact = "Higher values fool mobs farther away.")
    double radius = 10D;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
