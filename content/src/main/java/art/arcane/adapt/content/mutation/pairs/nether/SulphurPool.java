package art.arcane.adapt.content.mutation.pairs.nether;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Nether leading Brewing, first ability: every splash or lingering potion you throw leaves a patch of soul fire. A
 * harmful one sears whatever hostile stands in it and doses each creature that walks in later once with the potion's
 * lasting effects; a helpful one gives allies who walk in Fire Resistance and the lasting effects once. A creature the
 * splash itself hit is never dosed by the patch, and a new throw puts the old patch out.
 */
public final class SulphurPool extends PairAbility<SulphurPool.Config> {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final String FIELD_SLOT = "sulphur_pool";

  private final Map<UUID, Pool> pools = new ConcurrentHashMap<>();

  public SulphurPool(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_lantern"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().searDpsByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().durationTicksByLevel, level) * 50L, 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef thrower) || e.effects().isEmpty()
        || getActiveLevel(thrower) <= 0) {
      return;
    }
    Set<UUID> hit = new HashSet<>();
    for (LivingRef reached : e.affected().keySet()) {
      hit.add(reached.uuid());
    }
    fire(thrower, null, e.potion().location(), false, new Splash(List.copyOf(e.effects()), hit));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    List<EffectInstance> effects = Brews.effects(e.item());
    if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef thrower) || effects.isEmpty()
        || getActiveLevel(thrower) <= 0) {
      return;
    }
    fire(thrower, null, e.cloud().location(), false, new Splash(effects, new HashSet<>()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    end(e.player().uuid());
  }

  @Override
  public void unregister() {
    for (UUID owner : List.copyOf(pools.keySet())) {
      end(owner);
    }
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    Splash splash = context(Splash.class);
    Loc at = use.at();
    if (splash == null || at == null) {
      return Outcome.MISSED;
    }
    PlayerRef thrower = use.player();
    int level = use.level();
    end(thrower.uuid());
    double radius = byLevel(getConfig().radiusByLevel, level);
    int ticks = byLevel(getConfig().durationTicksByLevel, level);
    boolean harmful = Brews.anyHarmful(splash.effects());
    List<EffectInstance> lasting = lasting(splash.effects(), harmful);
    Pool pool = new Pool(thrower, at, radius, harmful, lasting, splash.hit(), ticks);
    pools.put(thrower.uuid(), pool);
    for (LivingRef inside : within(pool)) {
      pool.inside.add(inside.uuid());
    }
    if (harmful) {
      double dps = byLevel(getConfig().searDpsByLevel, level);
      pool.field = NetherKit.searField(this, thrower, FIELD_SLOT, new NetherKit.Disc(at, radius), dps, ticks,
          getConfig().checkTicks, (LivingRef living) -> burns(thrower, living));
    }
    long period = Math.max(1L, getConfig().checkTicks);
    pool.task = AdaptApi.scheduler().repeatAt(at, () -> tick(pool, period), period, period);
    draw(pool, at);
    return Outcome.QUIET;
  }

  /** The lasting effects a patch hands out: the harmful ones of a harmful potion, the helpful ones of a helpful one. */
  private static List<EffectInstance> lasting(List<EffectInstance> effects, boolean harmful) {
    List<EffectInstance> kept = new ArrayList<>();
    for (EffectInstance effect : effects) {
      if (!Brews.instant(effect.type()) && Brews.harmful(effect.type()) == harmful) {
        kept.add(effect);
      }
    }
    return kept;
  }

  private boolean burns(PlayerRef thrower, LivingRef living) {
    return !living.isInWater() && !TargetRules.isAlly(thrower, living)
        && (living instanceof PlayerRef || WitchsShelf.hostile(living));
  }

  private void tick(Pool pool, long period) {
    if (pools.get(pool.thrower.uuid()) != pool || !pool.thrower.isOnline()
        || pool.left.addAndGet((int) -period) <= 0) {
      end(pool.thrower.uuid(), pool);
      return;
    }
    Set<UUID> now = new HashSet<>();
    for (LivingRef living : within(pool)) {
      now.add(living.uuid());
      if (!pool.inside.contains(living.uuid()) && !pool.hit.contains(living.uuid()) && pool.dosed.add(living.uuid())) {
        enter(pool, living);
      }
    }
    pool.inside.clear();
    pool.inside.addAll(now);
  }

  private List<LivingRef> within(Pool pool) {
    Vec3 centre = pool.centre.position();
    Box box = Box.around(centre, pool.radius, 2D, pool.radius);
    List<LivingRef> inside = new ArrayList<>();
    for (EntityRef entity : pool.centre.world().entitiesIn(box,
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.isDead())) {
      LivingRef living = (LivingRef) entity;
      Vec3 feet = living.location().position();
      double dx = feet.x() - centre.x();
      double dz = feet.z() - centre.z();
      if (dx * dx + dz * dz <= pool.radius * pool.radius && feet.y() >= centre.y() - 1D && feet.y() <= centre.y() + 2D) {
        inside.add(living);
      }
    }
    return inside;
  }

  private void enter(Pool pool, LivingRef living) {
    PlayerRef thrower = pool.thrower;
    List<EffectInstance> given = new ArrayList<>();
    if (pool.harmful) {
      if (!burns(thrower, living) || isProtectedFriendly(thrower, living) || !canDamageTarget(thrower, living)) {
        return;
      }
      given.addAll(pool.lasting);
    } else {
      if (!TargetRules.isAlly(thrower, living)) {
        return;
      }
      given.add(EffectInstance.of(FIRE_RESISTANCE, getConfig().fireResistanceTicks, 0));
      given.addAll(pool.lasting);
    }
    for (EffectInstance effect : given) {
      Brews.give(living, effect);
    }
    BrewHits.record(thrower, living, given);
  }

  private void end(UUID owner) {
    Pool pool = pools.get(owner);
    if (pool != null) {
      end(owner, pool);
    }
  }

  private void end(UUID owner, Pool pool) {
    pools.remove(owner, pool);
    TaskHandle running = pool.task;
    if (running != null) {
      running.cancel();
    }
    NetherKit.SearField field = pool.field;
    if (field != null) {
      field.end();
    }
  }

  private void draw(Pool pool, Loc at) {
    PlayerRef thrower = pool.thrower;
    cue(at, new FxCue(NetherDeclarations.Cues.SULPHUR_POOL, FxArgs.builder()
            .integer("ticks", pool.ticks)
            .number("radius", pool.radius)
            .flag("harmful", pool.harmful)
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, thrower,
        (FxEmitter fallback) -> {
          int marks = Math.max(6, (int) Math.round(pool.radius * 4D));
          for (int mark = 0; mark < marks; mark++) {
            double angle = (Math.PI * 2D * mark) / marks;
            fallback.particle(Particles.SOUL_FIRE_FLAME, 1, Math.cos(angle) * pool.radius, 0.1D,
                Math.sin(angle) * pool.radius, 0.05D, 0.01D);
          }
          fallback.sound(Sounds.BLOCK_FIRE_AMBIENT, 0.3F, 1.2F);
        });
    PackScene ring = PackScene.open(this, at.add(0D, 0.05D, 0D), 32D, pool.ticks + 6, FxKind.AESTHETIC, thrower, 0.3D);
    if (ring != null) {
      ring.part(PackLook.EMBER_RING, SkillMaterial.NETHER_SOUL, Vec3.ZERO,
          new Vec3(pool.radius * 2D, 0.05D, pool.radius * 2D), Quat.IDENTITY, 0D);
      ring.part(PackLook.SOUL_FLAME, SkillMaterial.NETHER_SOUL, new Vec3(0D, 0.2D, 0D), new Vec3(0.5D, 0.5D, 0.5D),
          Quat.IDENTITY, 0D);
      ring.start(3, pool.ticks);
      ring.later(Math.max(1, pool.ticks - 5), () -> ring.end(5, 0.3D));
    }
  }

  private record Splash(List<EffectInstance> effects, Set<UUID> hit) {
  }

  private static final class Pool {
    private final PlayerRef thrower;
    private final Loc centre;
    private final double radius;
    private final boolean harmful;
    private final List<EffectInstance> lasting;
    private final Set<UUID> hit;
    private final Set<UUID> dosed = ConcurrentHashMap.newKeySet();
    private final Set<UUID> inside = ConcurrentHashMap.newKeySet();
    private final int ticks;
    private final AtomicInteger left;
    private volatile TaskHandle task;
    private volatile NetherKit.SearField field;

    private Pool(PlayerRef thrower, Loc centre, double radius, boolean harmful, List<EffectInstance> lasting,
                 Set<UUID> hit, int ticks) {
      this.thrower = thrower;
      this.centre = centre;
      this.radius = radius;
      this.harmful = harmful;
      this.lasting = lasting;
      this.hit = hit;
      this.ticks = ticks;
      this.left = new AtomicInteger(ticks);
    }
  }

  @ConfigDescription("Potions you splash leave a soul fire patch that sears hostile creatures and doses newcomers again.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Patch radius in blocks, at levels 1, 2 and 3.", impact = "Higher values cover more ground.")
    double[] radiusByLevel = {3D, 3.5D, 4D};
    @ConfigDoc(value = "How long a patch burns, in ticks, at levels 1, 2 and 3.", impact = "Higher values leave the patch longer.")
    int[] durationTicksByLevel = {80, 100, 120};
    @ConfigDoc(value = "Sear damage per second inside a harmful patch, at levels 1, 2 and 3.", impact = "Higher values burn harder.")
    double[] searDpsByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Fire Resistance a helpful patch gives allies who walk in, in ticks.", impact = "Higher values protect allies longer.")
    int fireResistanceTicks = 200;
    @ConfigDoc(value = "Ticks between two checks of who stands in the patch.", impact = "Lower values catch newcomers sooner at a small cost.")
    int checkTicks = 10;
  }
}
