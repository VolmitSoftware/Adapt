package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.adaptation.axe.AxeSwings;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Axes, third ability: a harmful splash or cloud you brewed links every creature it reaches for a few
 * seconds. The first axe blow of a swing on a linked creature then splits through every other linked creature the
 * struck one can see, at a share of the blow, and Sunders each.
 */
public final class RendingMist extends PairAbility<RendingMist.Config> {
  private static final Id MILK_BUCKET = Id.minecraft("milk_bucket");
  private static final Id SCRAPE = Id.minecraft("item.axe.scrape");
  private static final int MAX_THREADS = 8;
  private final Map<UUID, Map<UUID, Link>> links = new ConcurrentHashMap<>();
  private final Map<UUID, Long> fired = new ConcurrentHashMap<>();

  public RendingMist(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dragon_breath"));
  }

  @Override
  public void unregister() {
    links.clear();
    fired.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().linkMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0) {
      link(thrower, BrewHits.harmfulHits(this, e), BrewFx.color(e.effects()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    if (e.source() instanceof PlayerRef thrower && getActiveLevel(thrower) > 0) {
      link(thrower, BrewHits.harmfulHits(this, e), BrewFx.color(e.customEffects()));
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || links.isEmpty() || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef struck) || !AxeSwings.primary(e) || getActiveLevel(player) <= 0) {
      return;
    }
    Map<UUID, Link> mine = links.get(player.uuid());
    Link link = mine == null ? null : mine.get(struck.uuid());
    if (link == null || link.until() <= AdaptApi.clock().tick()) {
      return;
    }
    fire(player, struck, struck.location(), Mutations.farmed(player, struck), new Swing(struck, e.damage()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    if (!e.isCancelled() && MILK_BUCKET.equals(e.item().type())) {
      UUID drinker = e.player().uuid();
      for (Map<UUID, Link> mine : links.values()) {
        mine.remove(drinker);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID player = e.player().uuid();
    links.remove(player);
    fired.remove(player);
    for (Map<UUID, Link> mine : links.values()) {
      mine.remove(player);
    }
  }

  /** Links {@code hits} to {@code thrower} for the link length of their level; every hit already linked just restarts. */
  private void link(PlayerRef thrower, List<LivingRef> hits, Rgb color) {
    if (hits.isEmpty()) {
      return;
    }
    int level = getActiveLevel(thrower);
    long now = AdaptApi.clock().tick();
    Map<UUID, Link> mine = links.computeIfAbsent(thrower.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    mine.values().removeIf((Link old) -> old.until() <= now || !old.creature().isValid() || old.creature().isDead());
    long until = now + byLevel(getConfig().linkMillisByLevel, level) / 50L;
    boolean added = false;
    for (LivingRef hit : hits) {
      if (mine.containsKey(hit.uuid()) || mine.size() < getConfig().maxLinked) {
        added |= mine.put(hit.uuid(), new Link(hit, until, color)) == null;
      }
    }
    if (added) {
      fire(thrower, null, hits.getFirst().location(), false, new Splash());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Swing swing = context(Swing.class);
    if (swing == null) {
      return context(Splash.class) == null ? Outcome.MISSED : Outcome.QUIET;
    }
    PlayerRef player = use.player();
    long now = AdaptApi.clock().tick();
    Long last = fired.get(player.uuid());
    Map<UUID, Link> mine = links.get(player.uuid());
    if (mine == null || (last != null && last == now)) {
      return Outcome.MISSED;
    }
    LivingRef struck = swing.struck();
    double share = byLevel(getConfig().shareByLevel, use.level());
    double playerShare = byLevel(getConfig().playerShareByLevel, use.level());
    List<Link> others = new ArrayList<>();
    for (Link link : List.copyOf(mine.values())) {
      LivingRef other = link.creature();
      if (link.until() <= now || !other.isValid() || other.isDead()) {
        mine.remove(other.uuid());
      } else if (!other.uuid().equals(struck.uuid()) && other.world().equals(struck.world())
          && distance(struck, other) <= getConfig().reach) {
        others.add(link);
      }
    }
    others.sort(Comparator.comparingDouble((Link link) -> distance(struck, link.creature())));
    List<Link> torn = new ArrayList<>();
    for (Link link : others) {
      LivingRef other = link.creature();
      if (torn.size() < getConfig().maxLinked && TargetRules.harmable(this, player, other) && struck.hasLineOfSight(other)) {
        torn.add(link);
        rend(player, other, swing.damage() * (other instanceof PlayerRef ? playerShare : share));
      }
    }
    if (torn.isEmpty()) {
      return Outcome.MISSED;
    }
    fired.put(player.uuid(), now);
    thread(player, struck, torn);
    return Outcome.QUIET;
  }

  private static double distance(LivingRef a, LivingRef b) {
    return a.location().position().subtract(b.location().position()).length();
  }

  private void rend(PlayerRef player, LivingRef target, double damage) {
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && !target.isDead() && TargetRules.harmable(this, player, target)) {
        AbilityDamage.deal(target, damage, player);
        AxeSunder.stack(player, target);
      }
    });
  }

  private void thread(PlayerRef player, LivingRef struck, List<Link> torn) {
    FxArgs.Builder args = FxArgs.builder().color("color", torn.getFirst().color()).integer("count", Math.min(MAX_THREADS, torn.size()));
    args.vector("from", chest(struck));
    List<Vec3> ends = new ArrayList<>();
    for (int i = 0; i < Math.min(MAX_THREADS, torn.size()); i++) {
      Vec3 end = chest(torn.get(i).creature());
      args.vector("t" + i, end);
      ends.add(end);
    }
    Vec3 from = chest(struck);
    cue(struck, new FxCue(BrewingDeclarations.Cues.RENDING_MIST, args.build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          for (Vec3 end : ends) {
            Vec3 along = end.subtract(from);
            fallback.line(BrewFx.swirl(torn.getFirst().color()), along.x(), along.y(), along.z(), 6);
          }
          fallback.sound(SCRAPE, 0.5F, 1.1F);
        });
  }

  private static Vec3 chest(LivingRef creature) {
    Loc at = creature.location();
    return at.position().add(0D, creature.height() * 0.6D, 0D);
  }

  private record Link(LivingRef creature, long until, Rgb color) {
  }

  private record Swing(LivingRef struck, double damage) {
  }

  private record Splash() {
  }

  @ConfigDescription("Creatures your harmful splash or cloud touches are linked; an axe blow on one splits through the rest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a splash or cloud keeps a creature linked at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the link up longer.")
    long[] linkMillisByLevel = {6_000L, 8_000L, 10_000L};
    @ConfigDoc(value = "Share of your axe blow every other linked creature takes at levels 1, 2 and 3.", impact = "Higher values make the split hit harder.")
    double[] shareByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Share of your axe blow a linked player takes at levels 1, 2 and 3.", impact = "Higher values make the split deadlier in PvP.")
    double[] playerShareByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Most creatures one thrower keeps linked, and most one blow splits to.", impact = "Higher values let one throw tie a bigger group.")
    int maxLinked = 8;
    @ConfigDoc(value = "How far from the struck creature a linked creature still takes the split, in blocks.", impact = "Higher values reach scattered groups.")
    double reach = 12D;
  }
}
