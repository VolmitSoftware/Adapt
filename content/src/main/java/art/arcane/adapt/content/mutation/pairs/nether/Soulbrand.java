package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Enchanting, third ability: a creature you kill within a few seconds of hitting it with an enchanted
 * weapon or bow bursts in soul fire, hurting the creatures around it by the weapon's total enchantment levels. A
 * creature that dies to a burst bursts too, one tick later and each only once, so a crowd goes up in a chain.
 */
public final class Soulbrand extends PairAbility<Soulbrand.Config> {
  private static final DataKey<Integer> BRANDED = DataKey.adapt("nether-enchanting-branded", DataCodecs.INT);
  private static final int PRUNE_AT = 256;
  private static final long WINDOW_MILLIS = 1000L;
  private static final Id BLAZE_SHOOT = Id.minecraft("entity.blaze.shoot");
  private final Map<UUID, Mark> marks = new ConcurrentHashMap<>();
  private final Map<UUID, Deque<Long>> recent = playerState();

  public Soulbrand(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
  }

  @Override
  public void unregister() {
    marks.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().windowMillis, 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef projectile = e.projectile();
    if (e.isCancelled() || !(projectile.shooter() instanceof PlayerRef shooter) || getActiveLevel(shooter) <= 0) {
      return;
    }
    ItemRef bow = shooter.inventory().mainHand();
    int total = KindledBlade.total(bow);
    if (total > 0 && KindledBlade.weapon(bow)) {
      projectile.data().set(BRANDED, total);
    }
  }

  /** Remembers the enchantment total of the weapon that last hit a creature, per creature, for the kill window. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.entity() instanceof PlayerRef || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    Adaptation.MeleeContext melee = resolveMeleeContext(e, KindledBlade::weapon);
    if (melee != null) {
      int total = KindledBlade.total(melee.mainHand());
      if (total > 0) {
        mark(victim, melee.attacker(), total, false);
      }
      return;
    }
    Adaptation.ProjectileContext shot = resolveProjectileContext(e, (ProjectileRef p) -> p.data().has(BRANDED));
    if (shot != null) {
      mark(victim, shot.attacker(), shot.projectile().data().getOrDefault(BRANDED, 0), false);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    Mark mark = marks.remove(victim.uuid());
    if (e.platformCancelled() || mark == null || victim instanceof PlayerRef
        || AdaptApi.clock().millis() - mark.at > (mark.chained ? getConfig().chainWindowMillis : getConfig().windowMillis)) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(mark.owner);
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    Loc at = victim.location();
    Burst burst = new Burst(victim, at.add(0D, victim.height() * 0.5D, 0D), mark.total, mark.chained);
    if (mark.chained) {
      AdaptApi.scheduler().runAt(at, () -> bursts(owner, at, burst), getConfig().chainDelayTicks);
    } else {
      bursts(owner, at, burst);
    }
  }

  private void bursts(PlayerRef owner, Loc at, Burst burst) {
    if (owner.isValid() && getActiveLevel(owner) > 0) {
      fire(owner, burst.victim, at, false, burst);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Burst burst = context(Burst.class);
    PlayerRef owner = use.player();
    if (burst == null || !allow(owner)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    double radius = byLevel(c.radiusByLevel, use.level());
    double damage = Math.min(burst.total, byLevel(c.capByLevel, use.level()));
    NetherKit.blast(this, owner, burst.at, radius, damage, 1D, c.searTicks, 0D, c.pvpMultiplier,
        (LivingRef creature) -> {
          if (creature instanceof PlayerRef) {
            return true;
          }
          if (!TargetRules.harmable(this, owner, creature)) {
            return false;
          }
          mark(creature, owner, burst.total, true);
          return true;
        });
    cue(burst.at, new FxCue(NetherDeclarations.Cues.SOULBRAND, FxArgs.builder().number("radius", radius)
            .flag("chain", burst.chained).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback
            .burst(Particles.SOUL_FIRE_FLAME, 14, radius * 0.4D)
            .chord(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.7F, 1.4F, BLAZE_SHOOT, 0.3F, 0.8F));
    return Outcome.QUIET;
  }

  /** At most {@code burstsPerSecond} bursts per player each second. */
  private boolean allow(PlayerRef owner) {
    long now = AdaptApi.clock().millis();
    Deque<Long> times = recent.computeIfAbsent(owner.uuid(), (UUID id) -> new ArrayDeque<>());
    synchronized (times) {
      while (!times.isEmpty() && now - times.peekFirst() >= WINDOW_MILLIS) {
        times.pollFirst();
      }
      if (times.size() >= getConfig().burstsPerSecond) {
        return false;
      }
      times.addLast(now);
      return true;
    }
  }

  private void mark(LivingRef victim, PlayerRef owner, int total, boolean chained) {
    long now = AdaptApi.clock().millis();
    if (marks.size() > PRUNE_AT) {
      long window = Math.max(getConfig().windowMillis, getConfig().chainWindowMillis);
      marks.values().removeIf((Mark held) -> now - held.at > window);
    }
    marks.put(victim.uuid(), new Mark(owner.uuid(), total, now, chained));
  }

  private record Mark(UUID owner, int total, long at, boolean chained) {
  }

  private record Burst(LivingRef victim, Loc at, int total, boolean chained) {
  }

  @ConfigDescription("Creatures you kill with an enchanted weapon burst in soul fire, hurting the ones around them by the weapon's enchantment levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds after an enchanted hit in which a kill of that creature bursts.", impact = "Higher values let slow kills burst.")
    long windowMillis = 5000L;
    @ConfigDoc(value = "Most damage a burst deals, at levels 1, 2 and 3; the damage is the weapon's total enchantment levels up to this.", impact = "Higher values raise the burst on heavily enchanted weapons.")
    double[] capByLevel = {10D, 14D, 18D};
    @ConfigDoc(value = "Burst radius in blocks, at levels 1, 2 and 3.", impact = "Higher values reach more creatures.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Most bursts one player sets off in a second.", impact = "Higher values let chains run further.")
    int burstsPerSecond = 6;
    @ConfigDoc(value = "Share of the burst damage a player in range takes.", impact = "Higher values make bursts stronger in PvP.")
    double pvpMultiplier = 0.5D;
    @ConfigDoc(value = "Sear time on creatures the burst hurts, in ticks.", impact = "Higher values burn longer.")
    int searTicks = 60;
    @ConfigDoc(value = "Milliseconds in which a creature a burst hurt bursts too if it dies.", impact = "Higher values let chains reach slower deaths.")
    long chainWindowMillis = 2000L;
    @ConfigDoc(value = "Ticks a chained burst waits after the death that set it off.", impact = "Higher values slow the ripple.")
    long chainDelayTicks = 2L;

    public Config() {
      cooldownMillisByLevel = new long[]{0L, 0L, 0L};
    }
  }
}
