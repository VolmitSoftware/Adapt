package art.arcane.adapt.content.mutation.pairs.brewing;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemWorkSpeed;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Brewing leading Golemancy, first ability: Haste or Speed you splash on your golems makes them work faster, Strength
 * makes them hit harder and Resistance makes them take less damage, for a multiple of the potion's length. The time
 * runs, and the boost counts, only while you are online within reach of the golem.
 */
public final class QuickenedFrames extends PairAbility<QuickenedFrames.Config> {
  private static final int TICK_TICKS = 20;
  private static final long TICK_MILLIS = 1000L;

  /** The three boosts, each with the potion effects that give it and the golem data holding its remaining ticks. */
  enum Boost {
    WORK(DataKey.adapt("brewing-golem-boost-work", DataCodecs.INT), Id.minecraft("speed"), Set.of(Id.minecraft("speed"), Id.minecraft("haste"))),
    STRENGTH(DataKey.adapt("brewing-golem-boost-strength", DataCodecs.INT), Id.minecraft("strength"), Set.of(Id.minecraft("strength"))),
    RESIST(DataKey.adapt("brewing-golem-boost-resist", DataCodecs.INT), Id.minecraft("resistance"), Set.of(Id.minecraft("resistance")));

    private final DataKey<Integer> key;
    private final Id tint;
    private final Set<Id> effects;

    Boost(DataKey<Integer> key, Id tint, Set<Id> effects) {
      this.key = key;
      this.tint = tint;
      this.effects = effects;
    }

    Rgb color() {
      return BrewFx.color(List.of(EffectInstance.of(tint, TICK_TICKS, 0)));
    }

    static @Nullable Boost of(Id effect) {
      for (Boost boost : values()) {
        if (boost.effects.contains(effect)) {
          return boost;
        }
      }
      return null;
    }

    int remaining(EntityRef golem) {
      return golem.data().getOrDefault(key, 0);
    }
  }

  private final GolemWorkSpeed.Source speed = new GolemWorkSpeed.Source() {
    @Override
    public String id() {
      return getId().toString();
    }

    @Override
    public double intervalMultiplier(GolemHandle handle) {
      MobRef golem = handle.entity();
      PlayerRef owner = golem == null ? null : boosting(handle, golem, Boost.WORK);
      return owner == null ? 1D : 1D / Math.max(1D, byLevel(getConfig().workByLevel, getActiveLevel(owner)));
    }
  };

  public QuickenedFrames(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("clock"));
    setInterval(TICK_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().workByLevel, level), 1) + "x", 1);
    statLore(v, Format.f(byLevel(getConfig().lengthMultiplierByLevel, level), 0) + "x", 2);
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
  protected void onRuntimeActivated() {
    GolemWorkSpeed.register(speed);
  }

  @Override
  public void unregister() {
    GolemWorkSpeed.unregister(speed);
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower == null || getActiveLevel(thrower) <= 0 || Brews.anyHarmful(e.effects())) {
      return;
    }
    fire(thrower, null, e.potion().location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    UUID brewer = Brews.cloudBrewer(e.cloud());
    PlayerRef thrower = brewer != null && e.source() instanceof PlayerRef source && source.uuid().equals(brewer) ? source : null;
    if (thrower == null || e.isCancelled() || getActiveLevel(thrower) <= 0 || Brews.anyHarmful(e.customEffects())) {
      return;
    }
    fire(thrower, null, e.cloud().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    List<GolemHandle> golems;
    List<EffectInstance> effects;
    PotionSplashEvent splash = context(PotionSplashEvent.class);
    AreaEffectCloudApplyEvent cloud = context(AreaEffectCloudApplyEvent.class);
    if (splash != null) {
      golems = SplashedGolems.among(owner, splash.affected().keySet());
      effects = splash.effects();
    } else if (cloud != null) {
      golems = SplashedGolems.among(owner, new ArrayList<>(cloud.affected()));
      effects = cloud.customEffects();
    } else {
      return Outcome.MISSED;
    }
    double length = byLevel(getConfig().lengthMultiplierByLevel, use.level());
    boolean boosted = false;
    for (GolemHandle golem : golems) {
      for (EffectInstance effect : effects) {
        Boost boost = Boost.of(effect.type());
        double share = splash == null ? 1D : splash.intensity(golem.entity());
        int ticks = (int) Math.min(Integer.MAX_VALUE, Math.round(effect.durationTicks() * length * share));
        if (boost != null && !effect.isInfinite() && ticks > 0 && boost(owner, golem, boost, ticks, use.level())) {
          boosted = true;
        }
      }
    }
    return boosted ? Outcome.QUIET : Outcome.MISSED;
  }

  private boolean boost(PlayerRef owner, GolemHandle golem, Boost boost, int ticks, int level) {
    MobRef body = golem.entity();
    if (body.data().getOrDefault(boost.key, 0) >= ticks) {
      return false;
    }
    if (!isBoosted(body) && !makeRoom(owner, level)) {
      return false;
    }
    body.data().set(boost.key, ticks);
    pulse(owner, body, boost);
    return true;
  }

  private static boolean isBoosted(EntityRef golem) {
    for (Boost boost : Boost.values()) {
      if (boost.remaining(golem) > 0) {
        return true;
      }
    }
    return false;
  }

  /** Frees a roster slot for a newly boosted golem, taking it from the boosted golem with the least time left. */
  private boolean makeRoom(PlayerRef owner, int level) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return false;
    }
    int cap = byLevel(getConfig().maxBoostedByLevel, level);
    List<MobRef> boosted = new ArrayList<>();
    for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
      MobRef body = handle.entity();
      if (body != null && body.isValid() && isBoosted(body)) {
        boosted.add(body);
      }
    }
    if (boosted.size() < cap) {
      return true;
    }
    MobRef shortest = null;
    long least = Long.MAX_VALUE;
    for (MobRef body : boosted) {
      long left = 0L;
      for (Boost boost : Boost.values()) {
        left += boost.remaining(body);
      }
      if (left < least) {
        least = left;
        shortest = body;
      }
    }
    if (shortest == null) {
      return false;
    }
    for (Boost boost : Boost.values()) {
      shortest.data().remove(boost.key);
    }
    return true;
  }

  /** The online owner of {@code golem} when {@code boost} is running on it and the owner is within reach, else null. */
  @Nullable PlayerRef boosting(GolemHandle handle, EntityRef golem, Boost boost) {
    if (boost.remaining(golem) <= 0) {
      return null;
    }
    PlayerRef owner = AdaptApi.platform().host().player(handle.owner());
    return owner != null && near(owner, golem) && getActiveLevel(owner) > 0 ? owner : null;
  }

  private boolean near(PlayerRef owner, EntityRef golem) {
    double reach = getConfig().ownerReach;
    return owner.isOnline() && owner.location().sameWorld(golem.location())
        && owner.location().distanceSquared(golem.location()) <= reach * reach;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.damage() <= 0D) {
      return;
    }
    EntityRef victim = e.entity();
    if (Boost.RESIST.remaining(victim) > 0) {
      PlayerRef owner = ownerOf(victim, Boost.RESIST);
      if (owner != null) {
        e.setDamage(e.damage() * (1D - Math.min(1D, byLevel(getConfig().resistByLevel, getActiveLevel(owner)))));
      }
    }
    if (e instanceof EntityDamageByEntityEvent hit && !(victim instanceof PlayerRef) && Boost.STRENGTH.remaining(hit.damager()) > 0) {
      PlayerRef owner = ownerOf(hit.damager(), Boost.STRENGTH);
      if (owner != null) {
        e.setDamage(e.damage() * (1D + byLevel(getConfig().strengthByLevel, getActiveLevel(owner))));
      }
    }
  }

  private @Nullable PlayerRef ownerOf(EntityRef golem, Boost boost) {
    return GolemancyRuntime.handle(golem).map((GolemHandle handle) -> boosting(handle, golem, boost)).orElse(null);
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> tick(player));
      }
    }
  }

  /** Spends a second of every boost on the owner's golems within reach and draws the ones still boosted. */
  void tick(PlayerRef owner) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty() || getActiveLevel(owner) <= 0 || !owner.isOnline()) {
      return;
    }
    for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
      MobRef body = handle.entity();
      if (body == null || !body.isValid() || !isBoosted(body) || !near(owner, body)) {
        continue;
      }
      AdaptApi.scheduler().runEntity(body, () -> {
        for (Boost boost : Boost.values()) {
          int left = boost.remaining(body) - TICK_TICKS;
          if (left > 0) {
            body.data().set(boost.key, left);
            pulse(owner, body, boost);
          } else if (boost.remaining(body) > 0) {
            body.data().remove(boost.key);
          }
        }
      });
    }
  }

  private void pulse(PlayerRef owner, MobRef body, Boost boost) {
    Rgb color = boost.color();
    Loc at = body.location().add(0D, body.height() * 0.5D, 0D);
    FxArgs args = FxArgs.builder().text("kind", boost.name().toLowerCase(Locale.ROOT)).color("potion", color)
        .number("height", body.height()).build();
    cue(at, new FxCue(BrewingDeclarations.Cues.QUICKENED_FRAMES, args), FxPriority.TRANSITION, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback
            .particle(Particles.dust(color, 0.8F), 4, 0.3D, 0.4D, 0.3D, 0D, 0D)
            .sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.2F, boost == Boost.WORK ? 1.6F : 1.2F));
  }

  @ConfigDescription("Haste or Speed you splash on your golems makes them work faster, Strength makes them hit harder, Resistance makes them tougher, for longer than on you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as fast a golem works under Haste or Speed, at levels 1, 2 and 3.", impact = "Higher values make boosted golems work faster.")
    double[] workByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Share of extra damage a golem deals to creatures under Strength, at levels 1, 2 and 3. Players take no extra.", impact = "Higher values make boosted golems hit harder.")
    double[] strengthByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of damage a golem under Resistance does not take, at levels 1, 2 and 3.", impact = "Higher values make boosted golems tougher.")
    double[] resistByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "How many times as long the potion lasts on a golem, at levels 1, 2 and 3.", impact = "Higher values keep boosts running longer.")
    double[] lengthMultiplierByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "How close you must be to a golem for its boost to count and its time to run, in blocks.", impact = "Higher values let you work farther from boosted golems.")
    double ownerReach = 48D;
    @ConfigDoc(value = "How many golems can carry a boost at once, at levels 1, 2 and 3.", impact = "Higher values boost bigger armies.")
    int[] maxBoostedByLevel = {8, 12, 16};
  }
}
