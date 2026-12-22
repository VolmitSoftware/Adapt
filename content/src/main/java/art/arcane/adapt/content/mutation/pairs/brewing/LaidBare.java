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
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.adaptation.discovery.SpeciesBank;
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
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Discovery, second ability: creatures a harmful splash or cloud you brewed reaches are laid bare.
 * They glow for you and your teammates, the biggest shows its health, and for a few seconds every attacker hits a
 * species you have in your Field Notes harder by your banked bonus for it, scaled up, plus a flat share. Players hit
 * only glow for you.
 */
public final class LaidBare extends PairAbility<LaidBare.Config> {
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/brewing_laid_bare"), 300);
  private static final Rgb PARCHMENT = SkillMaterial.DISCOVERY_GLINT;
  private final Map<UUID, Map<UUID, Mark>> marks = new ConcurrentHashMap<>();

  public LaidBare(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glow_ink_sac"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().scaleByLevel, level), 1) + "x", 1);
    statLore(v, Format.pc(byLevel(getConfig().flatByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0) {
      List<LivingRef> hits = BrewHits.harmfulHits(this, e);
      if (!hits.isEmpty()) {
        fire(thrower, null, e.potion().location(), false, new Throw(hits, true));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    if (!e.isCancelled() && e.source() instanceof PlayerRef thrower && getActiveLevel(thrower) > 0) {
      List<LivingRef> hits = BrewHits.harmfulHits(this, e);
      if (!hits.isEmpty()) {
        fire(thrower, null, hits.getFirst().location(), false, new Throw(hits, false));
      }
    }
  }

  /** Every attacker's blow on a marked creature gains the best live mark on it, once. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || marks.isEmpty() || !(e.entity() instanceof LivingRef target) || target instanceof PlayerRef
        || AbilityDamage.fixed(e)) {
      return;
    }
    Map<UUID, Mark> on = marks.get(target.uuid());
    if (on == null) {
      return;
    }
    long now = AdaptApi.clock().tick();
    double best = 0D;
    for (Map.Entry<UUID, Mark> entry : List.copyOf(on.entrySet())) {
      Mark mark = entry.getValue();
      if (mark.until() <= now) {
        on.remove(entry.getKey());
      } else {
        best = Math.max(best, e.damage() * mark.share() + mark.flat());
      }
    }
    if (on.isEmpty()) {
      marks.remove(target.uuid());
    }
    if (best > 0D) {
      e.setDamage(e.damage() + best);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID player = e.player().uuid();
    for (Map<UUID, Mark> on : marks.values()) {
      on.remove(player);
    }
    marks.values().removeIf(Map::isEmpty);
    MarkViews.clearViewer(getId().toString(), player);
  }

  @Override
  public void unregister() {
    marks.clear();
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    Throw thrown = context(Throw.class);
    if (thrown == null) {
      return Outcome.MISSED;
    }
    PlayerRef thrower = use.player();
    int level = use.level();
    long now = AdaptApi.clock().tick();
    int glowTicks = (int) (getConfig().glowMillis / 50L);
    int playerGlowTicks = (int) (getConfig().playerGlowMillis / 50L);
    List<PlayerRef> viewers = viewers(thrower);
    LivingRef strongest = null;
    Set<Id> pages = new HashSet<>();
    int accents = 0;
    for (LivingRef hit : thrown.hits()) {
      if (TargetRules.isAlly(thrower, hit)) {
        continue;
      }
      if (hit instanceof PlayerRef) {
        glow(thrower, hit, playerGlowTicks);
        continue;
      }
      Id species = hit.type();
      boolean studied = DiscoveryFieldNotes.studied(thrower, species);
      boolean fresh = false;
      if (studied) {
        double flat = SpeciesBank.bonus(thrower, species) * byLevel(getConfig().scaleByLevel, level);
        Mark mark = new Mark(byLevel(getConfig().flatByLevel, level), flat, now + getConfig().markMillis / 50L);
        Mark old = marks.computeIfAbsent(hit.uuid(), (UUID ignored) -> new ConcurrentHashMap<>()).put(thrower.uuid(), mark);
        fresh = old == null || old.until() <= now;
      }
      for (PlayerRef viewer : viewers) {
        glow(viewer, hit, glowTicks);
      }
      if (strongest == null || hit.maxHealth() > strongest.maxHealth()) {
        strongest = hit;
      }
      boolean page = studied && thrown.splash() && pages.add(species) && pages.size() <= ACCENT_CAP;
      if ((fresh || page) && accents++ < ACCENT_CAP) {
        accent(thrower, hit, studied, page);
      }
    }
    if (strongest != null) {
      for (PlayerRef viewer : viewers) {
        health(viewer, strongest, glowTicks);
      }
    }
    return Outcome.QUIET;
  }

  /** The thrower and every online teammate near them. */
  private List<PlayerRef> viewers(PlayerRef thrower) {
    List<PlayerRef> viewers = new ArrayList<>();
    viewers.add(thrower);
    WorldRef world = thrower.world();
    double range = getConfig().allyRange * getConfig().allyRange;
    for (PlayerRef other : world.players()) {
      if (!other.uuid().equals(thrower.uuid()) && other.isOnline() && thrower.isOnTeamWith(other)
          && other.location().distanceSquared(thrower.location()) <= range) {
        viewers.add(other);
      }
    }
    return viewers;
  }

  private void glow(PlayerRef viewer, LivingRef target, int ticks) {
    if (!MarkViews.entity(getId().toString(), target.uuid().toString(), viewer, target, PARCHMENT, ticks)) {
      ViewerGlowPort.current().setFor(LAYER, target, viewer, PARCHMENT, ticks);
    }
  }

  private void health(PlayerRef viewer, LivingRef target, int ticks) {
    MarkPort marks = MarkPort.current();
    double notch = target.health() / Math.max(1D, target.maxHealth());
    if (marks.renders(viewer) && marks.healthBar(getId().toString(), "health", viewer, target, notch,
        MarkStyle.outline(PARCHMENT), ticks)) {
      return;
    }
    HudStatus.show(viewer, TextFormat.GOLD + Format.capitalizeWords(target.type().path().replace('_', ' '))
        + TextFormat.GRAY + "  " + Format.f(target.health(), 1) + " / " + Format.f(target.maxHealth(), 1));
  }

  private void accent(PlayerRef thrower, LivingRef target, boolean studied, boolean page) {
    double height = target.height();
    cue(target, new FxCue(BrewingDeclarations.Cues.LAID_BARE, FxArgs.builder().number("height", height)
            .number("radius", Math.max(0.4D, target.width() * 0.75D)).flag("studied", studied).flag("page", page).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, thrower, (FxEmitter fallback) -> {
          fallback.ring(Particles.DUST, Math.max(0.5D, target.width()), 10, height * 0.5D,
              new ParticleData.Dust(PARCHMENT, 0.7F));
          if (page) {
            fallback.sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.6F, 1.1F);
          }
        });
  }

  private record Throw(List<LivingRef> hits, boolean splash) {
  }

  /** One thrower's mark: a share of each blow plus flat damage, until a server tick. */
  private record Mark(double share, double flat, long until) {
  }

  @ConfigDescription("Creatures your harmful splash or cloud reaches glow for your team and take your Field Notes bonus from every attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Multiplier on your Field Notes banked bonus for the species at levels 1, 2 and 3, added as flat damage.", impact = "Higher values make studied species take more from every blow.")
    double[] scaleByLevel = {1.5D, 2.0D, 2.5D};
    @ConfigDoc(value = "Share of every blow added on a species in your Field Notes at levels 1, 2 and 3.", impact = "Higher values make every studied species take more.")
    double[] flatByLevel = {0.1D, 0.15D, 0.2D};
    @ConfigDoc(value = "How long a mark keeps the bonus on a creature, in milliseconds.", impact = "Higher values give the team longer to hit it.")
    long markMillis = 8_000L;
    @ConfigDoc(value = "How long a marked creature glows for you and your teammates, in milliseconds.", impact = "Higher values keep it visible longer.")
    long glowMillis = 10_000L;
    @ConfigDoc(value = "How long a player you splash glows for you alone, in milliseconds.", impact = "Higher values keep players in sight longer.")
    long playerGlowMillis = 5_000L;
    @ConfigDoc(value = "How far a teammate may be from you to see the glow, in blocks.", impact = "Higher values share the glow with a wider team.")
    double allyRange = 64D;
  }
}
