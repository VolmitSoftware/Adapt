package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.KillRules;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Chronos, second ability: kills at full Apex Predator ramp wind Second Chance's recharge back, and
 * every rewind lands in a Blood Frenzy scaled to the lowest health of the rewound seconds, free of Hunger, with the
 * ramp on the last target kept at half the cap or more.
 */
public final class Reprise extends PairAbility<Reprise.Config> {
  private static final Id HEARTBEAT = Id.minecraft("entity.warden.heartbeat");
  private static final double PACK_REACH = 32D;
  private final Map<UUID, Rewound> rewinds = playerState();
  private Subscription rewindHook = Subscription.NONE;

  public Reprise(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
    requires(SecondChance.ID, BloodFrenzy.ID, ApexPredator.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.duration(byLevel(c.refillMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(c.bigGameRefillMillisByLevel, level), 0), 2);
    statLore(v, Format.duration(c.manualFloorMillis, 0), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    SecondChance chance = PairAbility.owned(SecondChance.ID, SecondChance.class);
    if (chance != null) {
      rewindHook = chance.observe((PlayerRef player, SecondChance.Return path, boolean landed) -> {
        if (getActiveLevel(player) <= 0) {
          return;
        }
        if (landed) {
          arrive(chance, player, path);
        } else {
          rewinds.put(player.uuid(), new Rewound(path.castAt(), path.deathSave()));
        }
      });
    }
  }

  @Override
  public void unregister() {
    rewindHook.cancel();
    rewinds.clear();
    super.unregister();
  }

  /** A kill of a natural creature while the ramp on it stood at its cap. */
  // Read the environmental damage history before KillRules clears it at MONITOR.
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    ApexPredator apex = killer == null ? null : HunterKit.apex(killer);
    if (apex == null || victim instanceof PlayerRef || getActiveLevel(killer) <= 0) {
      return;
    }
    int cap = apex.getRampCap(apex.getActiveLevel(killer));
    if (apex.ramps.stacks(killer.uuid(), victim.uuid(), apex.getDecayMillis(), System.currentTimeMillis()) < cap) {
      return;
    }
    boolean farmed = Mutations.farmed(killer, victim)
        || KillRules.environmentalRecently(victim, KillRules.FARM_WINDOW_MILLIS);
    fire(killer, victim, victim.location(), farmed, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    SecondChance chance = PairAbility.owned(SecondChance.ID, SecondChance.class);
    PlayerRef player = use.player();
    if (e == null || chance == null || chance.getActiveLevel(player) <= 0) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    long refill = byLevel(HunterBigGameHunter.isLargeQuarry(e.entity()) ? c.bigGameRefillMillisByLevel
        : c.refillMillisByLevel, use.level());
    long taken = chance.reduceCooldown(player, refill, floor(player));
    if (taken <= 0L) {
      return Outcome.MISSED;
    }
    addStat(player, "hunter.reprise.refilled-millis", taken);
    thread(player, e.entity());
    return Outcome.QUIET;
  }

  /**
   * The charge left that a refill may not cut into: Second Chance comes back no sooner than the manual floor after a
   * rewind, or the save floor after a death save. A charge started by no rewind seen here, such as a save with no
   * history to return to, keeps the whole save floor.
   */
  long floor(PlayerRef player) {
    Rewound last = rewinds.get(player.uuid());
    if (last == null) {
      return getConfig().saveFloorMillis;
    }
    long floor = last.deathSave() ? getConfig().saveFloorMillis : getConfig().manualFloorMillis;
    return Math.max(0L, last.castAt() + floor - System.currentTimeMillis());
  }

  /** The rewind has landed: a hunger-free frenzy at the lowest health it rewound, and the ramp kept warm. */
  private void arrive(SecondChance chance, PlayerRef player, SecondChance.Return path) {
    BloodFrenzy frenzy = PairAbility.owned(BloodFrenzy.ID, BloodFrenzy.class);
    if (frenzy == null || !frenzy.isEnabled()) {
      return;
    }
    double lowest = chance.lowestHealth(player, path.markAt(), path.castAt());
    boolean granted = frenzy.frenzy(player, lowest, BloodFrenzy.Cause.ABILITY, false);
    keepRamp(player);
    if (granted) {
      addStat(player, "hunter.reprise.frenzies", 1);
      spiral(player);
    }
  }

  private void keepRamp(PlayerRef player) {
    ApexPredator apex = HunterKit.apex(player);
    if (apex == null) {
      return;
    }
    long now = System.currentTimeMillis();
    UUID last = apex.ramps.target(player.uuid(), Long.MAX_VALUE, now);
    if (last == null) {
      return;
    }
    int cap = apex.getRampCap(apex.getActiveLevel(player));
    int half = (int) Math.ceil(cap * getConfig().rampShareKept);
    EntityRef target = AdaptApi.platform().host().entity(last);
    if (target instanceof LivingRef living && living.isValid() && !living.isDead()) {
      HunterRamp.openAt(player, living, half);
      return;
    }
    int stacks = Math.max(half, apex.ramps.stacks(player.uuid(), last, Long.MAX_VALUE, now));
    apex.ramps.set(player.uuid(), last, Math.min(cap, stacks), now);
  }

  /** A gold and blood thread from the corpse into the hunter as the charge winds back; only the hunter sees it. */
  private void thread(PlayerRef player, LivingRef corpse) {
    Loc from = corpse.location().add(0D, corpse.height() * 0.5D, 0D);
    Loc chest = player.location().add(0D, 1D, 0D);
    Vec3 to = chest.position();
    cue(from, new FxCue(HunterPairCues.REPRISE, FxArgs.builder().integer("phase", 0).vector("to", to)
            .entity("viewer", player.uuid()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.only(player)
            .line(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.6F), to.x() - from.x(), to.y() - from.y(),
                to.z() - from.z(), 6)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.2F));
    if (PackScene.viewerNear(from, PACK_REACH)) {
      PackScene scene = PackScene.open(this, from, PACK_REACH, 16, FxKind.AESTHETIC, player, 1D,
          (PlayerRef viewer) -> viewer.uuid().equals(player.uuid()));
      if (scene != null) {
        int part = scene.part(PackLook.STRAND, SkillMaterial.CHRONOS_BRASS, Vec3.ZERO, new Vec3(0.2D, 0.2D, 0.2D),
            Quat.IDENTITY, 0D);
        scene.show();
        if (part >= 0) {
          scene.move(part, to.subtract(from.position()), new Vec3(0.2D, 0.2D, 0.2D), 10);
        }
        scene.later(10, () -> scene.end(4, 0.5D));
      }
    }
  }

  /** A ring of blood closes in on the hunter as the rewind lands and the frenzy starts; everyone near sees it. */
  private void spiral(PlayerRef player) {
    Loc feet = player.location();
    cue(feet, new FxCue(HunterPairCues.REPRISE, FxArgs.builder().integer("phase", 1).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .ring(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.8F), 1.2D, 10, 1D)
            .ring(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.6F), 0.6D, 6, 1D)
            .sound(HEARTBEAT, 0.8F, 1.2F));
    if (PackScene.viewerNear(feet, PACK_REACH)) {
      PackScene scene = PackScene.open(this, feet, PACK_REACH, 16, FxKind.AESTHETIC, player, 1D);
      if (scene != null) {
        scene.part(PackLook.BLOOD, SkillMaterial.HUNTER_BLOOD, new Vec3(0D, 1D, 0D), new Vec3(1.2D, 0.3D, 1.2D),
            Quat.IDENTITY, Math.PI / 6D);
        scene.show();
        scene.later(6, () -> scene.end(6, 0.1D));
      }
    }
  }

  private record Rewound(long castAt, boolean deathSave) {
  }

  @ConfigDescription("Kills at full Apex Predator ramp wind Second Chance back; every rewind lands in a hunger-free Blood Frenzy.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Recharge a kill at full ramp takes off Second Chance at levels 1, 2 and 3, in milliseconds.", impact = "Higher values bring the rewind back sooner.")
    long[] refillMillisByLevel = {10_000L, 15_000L, 20_000L};
    @ConfigDoc(value = "Recharge a big game kill at full ramp takes off at levels 1, 2 and 3, in milliseconds.", impact = "Higher values reward big game more.")
    long[] bigGameRefillMillisByLevel = {20_000L, 30_000L, 40_000L};
    @ConfigDoc(value = "Soonest Second Chance can come back after a manual rewind, in milliseconds.", impact = "Lower values allow rewinds closer together.")
    long manualFloorMillis = 45_000L;
    @ConfigDoc(value = "Soonest Second Chance can come back after a death save, in milliseconds.", impact = "Lower values allow saves closer together.")
    long saveFloorMillis = 90_000L;
    @ConfigDoc(value = "Share of the ramp cap the last target's ramp is raised to on a rewind.", impact = "Higher values land the rewind hotter.")
    double rampShareKept = 0.5D;
  }
}
