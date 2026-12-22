package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stealth leading Chronos, first ability: while Shadowmeld hides you, mobs near you move slower, as Stasis Field slows
 * them. At level 3 projectiles near you hang in the air until the meld breaks.
 */
public final class StillShadows extends PairAbility<StillShadows.Config> {
  private final Map<UUID, Field> domes = new ConcurrentHashMap<>();
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id CUE_RING = StealthDeclarations.cue("still_shadows");
  private static final Id CUE_HOLD = StealthDeclarations.cue("still_hold");
  private static final Id SAND = Id.minecraft("sand");
  private static final Id FALLING_DUST = Id.minecraft("falling_dust");
  private static final Id SAND_FALL = Id.minecraft("block.sand.fall");

  private final Map<UUID, Long> nextPulse = new ConcurrentHashMap<>();
  private final Map<UUID, List<Hold>> held = new ConcurrentHashMap<>();
  private final Map<UUID, Set<UUID>> spent = new ConcurrentHashMap<>();
  private final Set<UUID> stilling = ConcurrentHashMap.newKeySet();
  private final Map<UUID, FxAttach> rings = new ConcurrentHashMap<>();
  private final Map<UUID, FxAttach> holdsShown = new ConcurrentHashMap<>();

  public StillShadows(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobweb"));
    requires(StealthShadowmeld.ID);
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(slowedShare(byLevel(getConfig().slownessAmplifierByLevel, level),
        TimePort.current().entitiesAvailable()), 0), 2);
  }

  /** How much slower a mob moves: time scaled to 1/(2+amplifier) where time can be scaled, else Slowness at 15% a step. */
  static double slowedShare(int amplifier, boolean timeScaled) {
    return timeScaled ? 1D - 1D / (2D + amplifier) : (amplifier + 1) * 0.15D;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  private void pulse(PlayerRef player) {
    if (player.isDead() || !player.isSneaking()) {
      release(player);
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !StealthKit.melded(player)) {
      release(player);
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextPulse.get(player.uuid());
    if (next != null && now < next) {
      return;
    }
    nextPulse.put(player.uuid(), now + getConfig().pulseMillis);
    if (stilling.add(player.uuid())) {
      fire(player, null, player.location(), false);
    } else {
      still(player, level);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (!e.isSneaking()) {
      release(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    release(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    release(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    release(e.player());
    nextPulse.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    return still(use.player(), use.level()) ? Outcome.INSTANT : Outcome.MISSED;
  }

  private boolean still(PlayerRef player, int level) {
    double radius = byLevel(getConfig().radiusByLevel, level);
    Field dome = domes.get(player.uuid());
    if (dome == null || !dome.active()) {
      FieldPort.current().attach(player, FieldSpec.builder(AdaptIds.EntityStyles.STASIS, radius)
          .lifetimeTicks(getConfig().slownessTicks).owner(player)
          .args(FxArgs.builder().id("look", AdaptIds.Cues.STEALTH_STILL_DOME).number("alpha", 0D).build()).build())
          .ifPresent((Field opened) -> domes.put(player.uuid(), opened));
    }
    FxAttach ring = rings.computeIfAbsent(player.uuid(), (UUID id) -> Fx.attachOwn(this, player,
        new FxCue(CUE_RING, FxArgs.builder().number("radius", radius).build()), FxKind.AESTHETIC));
    if (!ring.active()) {
      fx(player.location(), FxPriority.TRAIL, FxKind.AESTHETIC, player).only(player)
          .ring(sand(), radius, 6, 0.1D);
    }
    int amplifier = byLevel(getConfig().slownessAmplifierByLevel, level);
    boolean freeze = level >= getConfig().projectilesFromLevel;
    int slowed = 0;
    int checked = 0;
    for (EntityRef entity : StealthCore.nearbyEntities(player.location(), radius, (EntityRef candidate) -> true)) {
      if (++checked > getConfig().maxEntities) {
        break;
      }
      if (entity instanceof MobRef mob && !mob.isDead()) {
        if (!UnarmedFx.timeScale(mob, 1D / (2D + amplifier), getConfig().slownessTicks)) {
          mob.addEffect(EffectInstance.of(SLOWNESS, getConfig().slownessTicks, amplifier).withParticles(false));
        }
        slowed++;
      }
    }
    if (freeze && (!AdaptApi.scheduler().isRegionized() || AdaptApi.scheduler().ownsArea(player.location(), radius, radius))) {
      long now = System.currentTimeMillis();
      List<Hold> hanging = held.computeIfAbsent(player.uuid(), (UUID id) -> new CopyOnWriteArrayList<>());
      Set<UUID> done = spent.computeIfAbsent(player.uuid(), (UUID id) -> ConcurrentHashMap.newKeySet());
      boolean changed = false;
      for (Hold hold : hanging) {
        if (hold.until() <= now || !hold.entity().isValid()) {
          hanging.remove(hold);
          done.add(hold.entity().uuid());
          letGo(hold.entity());
          changed = true;
        }
      }
      for (EntityRef entity : player.world().entitiesIn(player.boundingBox().expand(radius),
          (EntityRef candidate) -> candidate instanceof ProjectileRef)) {
        if (hanging.size() >= getConfig().maxProjectiles) {
          break;
        }
        if (!holding(hanging, entity) && !done.contains(entity.uuid()) && !((ProjectileRef) entity).isInBlock()) {
          if (!UnarmedFx.timeScale(entity, 0D, getConfig().slownessTicks)) {
            entity.setVelocity(Vec3.ZERO);
            entity.setGravity(false);
          }
          hanging.add(new Hold(entity, now + getConfig().maxHoldMillis, entity.location().position()));
          fx(entity.location(), FxPriority.TRAIL, FxKind.AESTHETIC, player).only(player)
              .sound(SAND_FALL, 0.25F, 1.3F);
          changed = true;
        }
      }
      if (changed) {
        showHolds(player, hanging);
      }
      FxAttach shown = holdsShown.get(player.uuid());
      if (shown == null || !shown.active()) {
        for (Hold hold : hanging) {
          fx(hold.entity().location(), FxPriority.TRAIL, FxKind.AESTHETIC, player).only(player)
              .particle(sand(), 1, 0D, -0.2D, 0D, 0.05D, 0D);
        }
      }
    }
    List<Hold> hanging = held.get(player.uuid());
    return slowed > 0 || hanging != null && !hanging.isEmpty();
  }

  /** Keeps the owner's sand threads in step with what is held: opened on the first, updated, ended with the last. */
  private void showHolds(PlayerRef player, List<Hold> hanging) {
    if (hanging.isEmpty()) {
      end(holdsShown.remove(player.uuid()));
      return;
    }
    FxArgs.Builder args = FxArgs.builder().integer("count", hanging.size());
    for (int index = 0; index < hanging.size(); index++) {
      Hold hold = hanging.get(index);
      args.entity("p" + index, hold.entity().uuid()).vector("at" + index, hold.at());
    }
    FxAttach shown = holdsShown.get(player.uuid());
    if (shown == null) {
      holdsShown.put(player.uuid(), Fx.attachOwn(this, player, new FxCue(CUE_HOLD, args.build()), FxKind.AESTHETIC));
    } else {
      shown.update(args.build());
    }
  }

  private static ParticleSpec sand() {
    return new ParticleSpec(FALLING_DUST, new ParticleData.Block(AdaptApi.platform().host().items().blockState(SAND)));
  }

  private static void end(@Nullable FxAttach attach) {
    if (attach != null) {
      attach.end();
    }
  }

  private static boolean holding(List<Hold> hanging, EntityRef entity) {
    for (Hold hold : hanging) {
      if (hold.entity().uuid().equals(entity.uuid())) {
        return true;
      }
    }
    return false;
  }

  private static void letGo(EntityRef projectile) {
    if (projectile.isValid()) {
      TimePort.current().clear(projectile);
      projectile.setGravity(true);
    }
  }

  private void release(PlayerRef player) {
    stilling.remove(player.uuid());
    end(rings.remove(player.uuid()));
    end(holdsShown.remove(player.uuid()));
    Field dome = domes.remove(player.uuid());
    if (dome != null) {
      dome.close();
    }
    spent.remove(player.uuid());
    List<Hold> hanging = held.remove(player.uuid());
    if (hanging == null) {
      return;
    }
    for (Hold hold : hanging) {
      letGo(hold.entity());
    }
  }

  @Override
  public void unregister() {
    for (List<Hold> hanging : held.values()) {
      for (Hold hold : hanging) {
        letGo(hold.entity());
      }
    }
    held.clear();
    spent.clear();
    rings.values().forEach(FxAttach::end);
    rings.clear();
    holdsShown.values().forEach(FxAttach::end);
    holdsShown.clear();
    nextPulse.clear();
    stilling.clear();
    super.unregister();
  }

  @ConfigDescription("While Shadowmeld hides you, mobs near you slow down; at level 3 projectiles near you hang still.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach in blocks of the slowing aura at levels 1, 2 and 3.", impact = "Higher values slow more mobs.")
    double[] radiusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Slowness amplifier at levels 1, 2 and 3; mobs run at 1/(2 + amplifier) speed where time can be scaled, else each step slows by 15%.", impact = "Higher values slow mobs more.")
    int[] slownessAmplifierByLevel = {0, 1, 2};
    @ConfigDoc(value = "Level from which projectiles near you hang in the air.", impact = "Lower values unlock it sooner.")
    int projectilesFromLevel = 3;
    @ConfigDoc(value = "How long each slowness pulse lasts, in ticks.", impact = "Higher values keep mobs slow a little after you leave.")
    int slownessTicks = 30;
    @ConfigDoc(value = "Time between two aura pulses, in milliseconds.", impact = "Lower values react faster but scan more.")
    long pulseMillis = 1_000L;
    @ConfigDoc(value = "Most entities checked on each pulse.", impact = "Bounds the work per pulse.")
    int maxEntities = 32;
    @ConfigDoc(value = "Most projectiles held at once.", impact = "Bounds the projectiles kept hanging.")
    int maxProjectiles = 16;
    @ConfigDoc(value = "Longest a projectile hangs before it falls, in milliseconds.", impact = "Higher values keep projectiles still longer.")
    long maxHoldMillis = 10_000L;
  }

  private record Hold(EntityRef entity, long until, Vec3 at) {
  }
}
