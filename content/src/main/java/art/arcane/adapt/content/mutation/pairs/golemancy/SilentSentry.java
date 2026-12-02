package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthAssassinate;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemTeleport;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Stealth, first ability: your Guardian golems stay invisible and silent until a mob targets you.
 * Then one appears behind it, and its first hit lands with part of your Assassinate.
 */
public final class SilentSentry extends PairAbility<SilentSentry.Config> {
  private static final byte BOTH = HiddenGolems.INVISIBLE | HiddenGolems.SILENT;
  private final Map<UUID, Hidden> hidden = new ConcurrentHashMap<>();
  private final Map<UUID, UUID> ambushes = new ConcurrentHashMap<>();
  private final Golems.Cooldowns golems = new Golems.Cooldowns();

  public SilentSentry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().golemCooldownMillisByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return !hidden.isEmpty() || super.hasTickDemand();
  }

  @Override
  public void unregister() {
    for (Hidden golem : List.copyOf(hidden.values())) {
      show(golem.body());
    }
    ambushes.clear();
    golems.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (Hidden golem : List.copyOf(hidden.values())) {
      PlayerRef owner = AdaptApi.platform().host().player(golem.owner());
      if (owner == null || !golem.body().isValid() || golem.body().isDead()) {
        show(golem.body());
      }
    }
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> hide(player));
      }
    }
  }

  /** Hides the player's Guardians near them that are ready to ambush; shows them all when the player lost it. */
  void hide(PlayerRef player) {
    boolean holds = getActiveLevel(player) > 0;
    long now = System.currentTimeMillis();
    for (GolemHandle golem : Golems.near(player, getConfig().hideRadius, (GolemHandle h) -> Golems.runs(h, GolemCoreType.GUARDIAN))) {
      MobRef body = golem.entity();
      if (!holds) {
        show(body);
      } else if (!hidden.containsKey(body.uuid()) && golems.ready(golem.id(), now)) {
        hidden.put(body.uuid(), new Hidden(player.uuid(), body));
        AdaptApi.scheduler().runEntity(body, () -> HiddenGolems.hide(body, BOTH));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID owner = e.player().uuid();
    for (Hidden golem : List.copyOf(hidden.values())) {
      if (golem.owner().equals(owner)) {
        show(golem.body());
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    for (EntityRef entity : e.entities()) {
      if (!(entity instanceof MobRef)) {
        continue;
      }
      if (e.phase() == ChunkEntitiesEvent.Phase.UNLOAD) {
        if (hidden.remove(entity.uuid()) != null) {
          HiddenGolems.show(entity, BOTH);
        }
      } else {
        hidden.remove(entity.uuid());
        HiddenGolems.restore(entity);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityTargetEvent e) {
    if (e.isCancelled() || !(e.target() instanceof PlayerRef owner) || !(e.entity() instanceof LivingRef mob)
        || Golems.of(mob).isPresent() || getActiveLevel(owner) <= 0 || sentry(owner) == null) {
      return;
    }
    fire(owner, mob, mob.location(), false);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof MobRef golem) || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    UUID target = ambushes.get(golem.uuid());
    if (target == null || !target.equals(victim.uuid())) {
      return;
    }
    ambushes.remove(golem.uuid());
    PlayerRef owner = Golems.of(golem).map(Golems::owner).orElse(null);
    int assassinate = owner == null ? 0 : Golems.level(StealthAssassinate.ID, owner);
    int level = owner == null ? 0 : getActiveLevel(owner);
    if (assassinate <= 0 || level <= 0) {
      return;
    }
    double bonus = getConfig().ambushBonusPerAssassinateLevel * assassinate * byLevel(getConfig().shareByLevel, level);
    e.setDamage(e.damage() * (1D + bonus));
    cue(victim.location().add(0, victim.height() * 0.6D, 0), FxCue.of(GolemancyDeclarations.CUE_SENTRY_AMBUSH),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx.burst(Particles.CRIT, 12, 0.3D));
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef mob = use.target();
    PlayerRef owner = use.player();
    GolemHandle sentry = sentry(owner);
    if (mob == null || sentry == null || !canPVE(owner, mob)) {
      return Outcome.MISSED;
    }
    MobRef body = sentry.entity();
    golems.start(sentry.id(), System.currentTimeMillis(), byLevel(getConfig().golemCooldownMillisByLevel, use.level()));
    show(body);
    ambushes.put(body.uuid(), mob.uuid());
    Vec3 facing = mob.location().direction();
    Vec3 flat = new Vec3(facing.x(), 0D, facing.z());
    Loc behind = flat.length() < 1.0E-3D ? mob.location() : mob.location().add(flat.normalize().multiply(-getConfig().behindDistance));
    GolemTeleport.teleport(sentry, behind);
    long until = System.currentTimeMillis() + getConfig().commandMillis;
    AdaptApi.scheduler().runEntity(body, () -> GolemancyRuntime.brain(body).ifPresent((GolemBrain brain) -> brain.command(mob, until)));
    cue(behind.add(0, 1, 0), FxCue.of(GolemancyDeclarations.CUE_SHADOW_STEP), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter emitter) -> emitter.burst(Particles.SMOKE, 10, 0.4D));
    return Outcome.INSTANT;
  }

  /** The nearest hidden Guardian of the player within ambush reach, or null. */
  private @Nullable GolemHandle sentry(PlayerRef owner) {
    return Golems.nearest(Golems.near(owner, getConfig().ambushRadius,
        (GolemHandle h) -> hidden.containsKey(h.entity().uuid())), owner.location());
  }

  private void show(MobRef body) {
    if (hidden.remove(body.uuid()) == null) {
      return;
    }
    AdaptApi.scheduler().runEntity(body, () -> HiddenGolems.show(body, BOTH));
  }

  private record Hidden(UUID owner, MobRef body) {
  }

  @ConfigDescription("Your Guardian golems stay hidden until a mob targets you, then strike it from behind.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the ambush bonus the first hit deals at levels 1, 2 and 3.", impact = "Higher values make ambushes hit harder.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Time each Guardian waits before it hides again after an ambush at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let Guardians ambush more often.")
    long[] golemCooldownMillisByLevel = {30_000L, 20_000L, 15_000L};
    @ConfigDoc(value = "Extra damage share of the first hit per level of Assassinate you have, before the level share.", impact = "Higher values make ambushes hit harder.")
    double ambushBonusPerAssassinateLevel = 0.5D;
    @ConfigDoc(value = "Blocks from you within which Guardians hide.", impact = "Higher values hide golems farther away.")
    double hideRadius = 24D;
    @ConfigDoc(value = "Blocks from you within which a hidden Guardian answers a mob targeting you.", impact = "Higher values ambush from farther away.")
    double ambushRadius = 16D;
    @ConfigDoc(value = "Blocks behind the mob the Guardian appears.", impact = "Higher values appear farther back.")
    double behindDistance = 1.5D;
    @ConfigDoc(value = "How long the Guardian stays on the ambushed mob, in milliseconds.", impact = "Higher values keep it on the mob longer.")
    long commandMillis = 10_000L;
  }
}
