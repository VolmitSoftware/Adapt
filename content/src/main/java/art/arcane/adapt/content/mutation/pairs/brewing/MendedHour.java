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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Chronos, first ability: a Healing or Regeneration potion you brewed, drunk or splashed, returns you,
 * your allies and your pets to the best health they held in the last few seconds and strips the harmful effects they
 * caught in that time. Health is read from the value each target held just before every hit, so a target is only
 * tracked when it is a player, a tamed pet or a built golem, and a hit costs one small sample.
 */
public final class MendedHour extends PairAbility<MendedHour.Config> {
  private static final List<Id> TONICS = List.of(Brews.INSTANT_HEALTH, Brews.REGENERATION);
  private static final int MAX_STRAY_TRAILS = 256;
  private final Map<UUID, Trail> players = playerState();
  private final Map<UUID, Trail> others = new ConcurrentHashMap<>();

  public MendedHour(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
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
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  public void unregister() {
    others.clear();
    super.unregister();
  }

  private static boolean tracked(LivingRef entity) {
    return entity instanceof PlayerRef || entity.has(EntityTrait.TAMEABLE) || entity instanceof MobRef mob && mob.isPlayerCreated();
  }

  private static long now() {
    return AdaptApi.clock().tick() * 50L;
  }

  private @Nullable Trail trail(LivingRef entity, boolean create) {
    Map<UUID, Trail> map = entity instanceof PlayerRef ? players : others;
    if (!create) {
      return map.get(entity.uuid());
    }
    if (map == others && others.size() > MAX_STRAY_TRAILS) {
      long cutoff = now() - getConfig().retainMillis;
      others.values().removeIf((Trail trail) -> trail.idleSince(cutoff));
    }
    return map.computeIfAbsent(entity.uuid(), (UUID ignored) -> new Trail());
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDamageEvent e) {
    if (!e.isCancelled() && e.entity() instanceof LivingRef living && tracked(living) && living.health() > 0D) {
      trail(living, true).sample(now(), living.health(), getConfig().retainMillis, getConfig().maxSamples);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    EffectInstance gained = e.newEffect();
    boolean arrives = e.action() == EntityPotionEffectEvent.Action.ADDED || e.action() == EntityPotionEffectEvent.Action.CHANGED;
    if (!e.isCancelled() && arrives && gained != null && tracked(e.entity()) && Brews.harmful(e.modifiedType())) {
      trail(e.entity(), true).gain(e.modifiedType(), now());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    others.remove(e.entity().uuid());
    players.remove(e.entity().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (!e.isCancelled() && Brews.brewedBy(e.item(), player) && Brews.carries(Brews.effects(e.item()), TONICS)
        && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, new Targets(List.of(player)));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower == null || getActiveLevel(thrower) <= 0 || !Brews.carries(e.effects(), TONICS)) {
      return;
    }
    List<LivingRef> reached = new ArrayList<>();
    for (Map.Entry<LivingRef, Double> hit : e.affected().entrySet()) {
      LivingRef target = hit.getKey();
      if (hit.getValue() > 0D && target.isValid() && TargetRules.isAlly(thrower, target)) {
        reached.add(target);
      }
    }
    if (!reached.isEmpty()) {
      fire(thrower, null, e.potion().location(), false, new Targets(reached));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Targets targets = context(Targets.class);
    if (targets == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long now = now();
    long window = byLevel(getConfig().windowMillisByLevel, use.level());
    int mended = 0;
    for (LivingRef target : targets.reached()) {
      if (mend(player, target, now, window) && mended++ < ACCENT_CAP) {
        Loc at = target.location();
        double height = target.height();
        cue(at, new FxCue(BrewingDeclarations.Cues.MENDED_HOUR, FxArgs.builder().number("height", height)
                .number("radius", Math.max(0.5D, target.width())).flag("first", mended == 1).build()),
            FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
              fallback.ring(Particles.REVERSE_PORTAL, 0.8D, 12, height * 0.5D);
              if (target.uuid().equals(player.uuid())) {
                fallback.sound(Sounds.BLOCK_BELL_RESONATE, 0.25F, 1.6F);
              }
            });
      }
    }
    if (mended <= 0) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** Returns {@code target} to its best health of the window and drops the harmful effects it caught in it. */
  private boolean mend(PlayerRef owner, LivingRef target, long now, long window) {
    if (!target.isValid() || target.isDead() || target.health() <= 0D) {
      return false;
    }
    Trail trail = trail(target, false);
    double current = target.health();
    double best = trail == null ? current : trail.best(now - window, current);
    double lost = Math.max(0D, best - current);
    double give = target instanceof PlayerRef
        ? Math.min(lost * getConfig().playerShare, getConfig().playerCapHealth) : lost;
    boolean healed = give > 0D;
    if (healed) {
      target.heal(give);
    }
    boolean cleansed = false;
    if (trail != null) {
      for (Id type : trail.gainedSince(now - window)) {
        if (target.hasEffect(type)) {
          target.removeEffect(type);
          cleansed = true;
        }
      }
    }
    return healed || cleansed;
  }

  private record Targets(List<LivingRef> reached) {
  }

  private record Sample(long at, double health) {
  }

  private static final class Trail {
    private final Deque<Sample> samples = new ArrayDeque<>();
    private final Map<Id, Long> gains = new HashMap<>();

    synchronized void sample(long at, double health, long retain, int max) {
      samples.addLast(new Sample(at, health));
      while (samples.size() > max || !samples.isEmpty() && samples.peekFirst().at() < at - retain) {
        samples.removeFirst();
      }
      gains.values().removeIf((Long gained) -> gained < at - retain);
    }

    synchronized void gain(Id type, long at) {
      gains.put(type, at);
    }

    synchronized double best(long from, double current) {
      double best = current;
      for (Sample sample : samples) {
        if (sample.at() >= from) {
          best = Math.max(best, sample.health());
        }
      }
      return best;
    }

    synchronized List<Id> gainedSince(long from) {
      List<Id> types = new ArrayList<>();
      for (Map.Entry<Id, Long> gain : gains.entrySet()) {
        if (gain.getValue() >= from) {
          types.add(gain.getKey());
        }
      }
      return types;
    }

    synchronized boolean idleSince(long cutoff) {
      Sample last = samples.peekLast();
      long newest = last == null ? 0L : last.at();
      for (Long gained : gains.values()) {
        newest = Math.max(newest, gained);
      }
      return newest < cutoff;
    }
  }

  @ConfigDescription("A Healing or Regeneration potion you brewed returns you, your allies and your pets to their recent best health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far back the best health is read at levels 1, 2 and 3, in milliseconds.", impact = "Higher values undo older damage.")
    long[] windowMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Share of the lost health a player gets back; pets and golems get all of it.", impact = "Higher values make players heal more of a burst.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Most health a player gets back from one potion.", impact = "Higher values let one potion undo bigger bursts.")
    double playerCapHealth = 8D;
    @ConfigDoc(value = "How long a health sample is kept, in milliseconds; keep it at least as long as the longest window.", impact = "Higher values use a little more memory.")
    long retainMillis = 6_000L;
    @ConfigDoc(value = "Most health samples kept per target.", impact = "Higher values keep more of a fast fight.")
    int maxSamples = 48;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 12_000L};
    }
  }
}
