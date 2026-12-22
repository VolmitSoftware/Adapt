package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.sword.SwordDuels;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Discovery, third ability: a short chain of sword hits on one creature reads its whole kind. The
 * creature and others of its species nearby are exposed for a while: they glow for you alone, show you their health
 * and take more damage from you, your pets and your golems. When one dies the exposure moves to another of its kind.
 * Against a player only the struck player is exposed, for less, and never glows.
 */
public final class DuelNotes extends PairAbility<DuelNotes.Config> {
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/swords_exposed"), 650);
  private static final long TICK_MILLIS = 50L;

  /** The chain of sword hits that read a creature, carried into {@link #run} as the context. */
  private record Read(LivingRef target) {
  }

  private record Chain(UUID target, int hits, long at) {
  }

  /** One player's exposed group: who they are, until when, and whether it is a single struck player. */
  private record Exposure(PlayerRef owner, Map<UUID, LivingRef> marked, long until, boolean single) {
  }

  private final Map<UUID, Chain> chains = playerState();
  private final Map<UUID, Exposure> exposures = new ConcurrentHashMap<>();

  public DuelNotes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("book"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().hitsByLevel, level), 1);
    statLore(v, byLevel(getConfig().groupByLevel, level), 2);
    statLore(v, byLevel(getConfig().radiusByLevel, level), 3);
    statLore(v, Format.duration(byLevel(getConfig().exposeMillisByLevel, level), 0), 4);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 5);
    statLore(v, Format.pc(byLevel(getConfig().playerBonusByLevel, level), 0), 6);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (e.entity() instanceof LivingRef victim) {
      expose(e, victim);
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat != null) {
      chain(e, combat.attacker(), combat.target(), combat.level());
    }
  }

  /** Adds the bonus to a hit from the owner, their pets or their golems on an exposed creature. */
  private void expose(EntityDamageByEntityEvent e, LivingRef victim) {
    long now = DuelHelpers.now();
    LivingRef source = DuelHelpers.attacker(e);
    for (Exposure exposure : exposures.values()) {
      PlayerRef owner = exposure.owner();
      if (exposure.until() < now || !exposure.marked().containsKey(victim.uuid()) || source == null) {
        continue;
      }
      int level = getActiveLevel(owner);
      boolean own = source.uuid().equals(owner.uuid());
      if (level <= 0 || (exposure.single() && !own)
          || !(own || TamePets.isOwnedPet(source, owner.uuid()) || DuelHelpers.ownsGolem(owner, source))) {
        continue;
      }
      double bonus = exposure.single() ? byLevel(getConfig().playerBonusByLevel, level) : byLevel(getConfig().bonusByLevel, level);
      e.setDamage(e.damage() * (1D + bonus));
      if (own && !exposure.single()) {
        showHealth(owner, victim, e.damage());
      }
      return;
    }
  }

  private void chain(EntityDamageByEntityEvent e, PlayerRef player, LivingRef target, int level) {
    long now = DuelHelpers.now();
    Chain previous = chains.get(player.uuid());
    int hits = previous != null && previous.target().equals(target.uuid()) && now - previous.at() <= getConfig().chainGapMillis
        ? previous.hits() + 1 : 1;
    if (hits < byLevel(getConfig().hitsByLevel, level)) {
      chains.put(player.uuid(), new Chain(target.uuid(), hits, now));
      return;
    }
    chains.remove(player.uuid());
    fire(player, target, target.location(), false, new Read(target));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    for (Exposure exposure : exposures.values()) {
      if (!exposure.marked().containsKey(victim.uuid())) {
        continue;
      }
      PlayerRef owner = exposure.owner();
      exposure.marked().remove(victim.uuid());
      int level = getActiveLevel(owner);
      long now = DuelHelpers.now();
      if (exposure.single() || level <= 0 || exposure.until() < now) {
        exposures.remove(owner.uuid(), exposure);
        continue;
      }
      LivingRef next = successor(owner, victim, exposure, level);
      if (next != null) {
        exposure.marked().put(next.uuid(), next);
        glow(owner, next, exposure.until() - now);
        send(owner, next, victim.location().position(), false);
      } else if (exposure.marked().isEmpty()) {
        exposures.remove(owner.uuid(), exposure);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    chains.remove(e.player().uuid());
    release(e.player());
  }

  @Override
  public Outcome run(BlockUse use) {
    Read read = context(Read.class);
    if (read == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef target = read.target();
    int level = use.level();
    long now = DuelHelpers.now();
    long window = byLevel(getConfig().exposeMillisByLevel, level);
    boolean single = target instanceof PlayerRef;
    Map<UUID, LivingRef> marked = new ConcurrentHashMap<>();
    Map<UUID, LivingRef> order = new LinkedHashMap<>();
    order.put(target.uuid(), target);
    if (!single) {
      int room = byLevel(getConfig().groupByLevel, level);
      for (LivingRef other : SwordsKit.around(player, target.location(), byLevel(getConfig().radiusByLevel, level))) {
        if (order.size() > room) {
          break;
        }
        if (kin(player, target, other)) {
          order.put(other.uuid(), other);
        }
      }
    }
    marked.putAll(order);
    release(player);
    exposures.put(player.uuid(), new Exposure(player, marked, now + window, single));
    HudStatus.duration(player.uuid(), this, now, window);
    Vec3 origin = target.location().position();
    for (LivingRef living : order.values()) {
      if (!single) {
        glow(player, living, window);
      }
      send(player, living, origin, living == target);
    }
    if (!single) {
      showHealth(player, target, 0D);
    }
    return Outcome.QUIET;
  }

  /** Whether {@code other} is another creature of {@code target}'s species the player may hurt. */
  private boolean kin(PlayerRef player, LivingRef target, LivingRef other) {
    return !(other instanceof PlayerRef) && !other.uuid().equals(target.uuid()) && other.type().equals(target.type())
        && TargetRules.harmable(this, player, other);
  }

  private LivingRef successor(PlayerRef owner, LivingRef dead, Exposure exposure, int level) {
    for (LivingRef other : SwordsKit.around(owner, dead.location(), byLevel(getConfig().radiusByLevel, level))) {
      if (kin(owner, dead, other) && !exposure.marked().containsKey(other.uuid())) {
        return other;
      }
    }
    return null;
  }

  private void glow(PlayerRef owner, LivingRef target, long millis) {
    ViewerGlowPort.current().setFor(LAYER, target, owner, SkillMaterial.DISCOVERY_GLINT, (int) Math.max(1L, millis / TICK_MILLIS));
  }

  /** Lifts the owner's exposure and the outlines it drew. */
  private void release(PlayerRef owner) {
    Exposure previous = exposures.remove(owner.uuid());
    if (previous == null) {
      return;
    }
    for (LivingRef living : previous.marked().values()) {
      ViewerGlowPort.current().unset(LAYER, living.uuid(), living.entityId(), owner);
    }
  }

  private void send(PlayerRef owner, LivingRef at, Vec3 from, boolean origin) {
    FxArgs args = FxArgs.builder().entity("viewer", owner.uuid()).vector("from", from).flag("origin", origin).build();
    cue(at.location().add(0D, at.height() * 0.5D, 0D), new FxCue(SwordsPairCues.DUEL_NOTES, args), FxPriority.COMBAT,
        FxKind.FUNCTIONAL, owner, (FxEmitter emitter) -> emitter
            .only(owner)
            .particle(Particles.ENCHANT, 8, 0.3D, 0.5D, 0.3D, 0.5D, 0D)
            .sound(origin ? Sounds.ITEM_BOOK_PAGE_TURN : Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, origin ? 1.2F : 1.6F));
  }

  /** Shows the owner alone the creature's health once {@code incoming} lands. */
  private static void showHealth(PlayerRef owner, LivingRef target, double incoming) {
    double max = SwordDuels.maxHealth(target);
    double left = Math.max(0D, target.health() - incoming);
    HudStatus.show(owner, TextFormat.RED + Format.f(left, 1) + TextFormat.GRAY + " / " + TextFormat.RED + Format.f(max, 1));
  }

  @ConfigDescription("A short chain of sword hits exposes a creature and its kind nearby: they glow for you and take more damage from you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sword hits in a row on one creature that expose it, at levels 1, 2 and 3.", impact = "Lower values expose sooner.")
    int[] hitsByLevel = {4, 3, 3};
    @ConfigDoc(value = "Milliseconds allowed between hits of the chain.", impact = "Higher values keep the chain through slower fights.")
    long chainGapMillis = 3_000L;
    @ConfigDoc(value = "Others of the creature's species exposed with it, at levels 1, 2 and 3.", impact = "Higher values expose bigger packs.")
    int[] groupByLevel = {4, 6, 8};
    @ConfigDoc(value = "Blocks around the struck creature searched for its kind, at levels 1, 2 and 3.", impact = "Higher values reach pack members farther away.")
    double[] radiusByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "How long the exposure lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the pack exposed longer.")
    long[] exposeMillisByLevel = {8_000L, 10_000L, 12_000L};
    @ConfigDoc(value = "Extra damage exposed creatures take from you, your pets and your golems, at levels 1, 2 and 3, as a share.", impact = "Higher values make exposed creatures fall faster.")
    double[] bonusByLevel = {0.2D, 0.25D, 0.3D};
    @ConfigDoc(value = "Extra damage an exposed player takes from you alone, at levels 1, 2 and 3, as a share.", impact = "Higher values make duels against players harder to survive.")
    double[] playerBonusByLevel = {0.1D, 0.15D, 0.2D};
  }
}
