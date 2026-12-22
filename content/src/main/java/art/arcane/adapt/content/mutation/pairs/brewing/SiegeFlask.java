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
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemCombat;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.minion.MinionTargeting;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Golemancy, third ability: creatures your harmful splash or lingering brew hits are marked. Your
 * fighting golems within reach of a mark drop their work and go for it, hit it harder, and return to their jobs when the
 * mark ends or the creature dies.
 */
public final class SiegeFlask extends PairAbility<SiegeFlask.Config> {
  private static final long TICK_MILLIS = 1000L;
  /** Marks by owner, then by marked creature. */
  private final Map<UUID, Map<UUID, Mark>> marks = new ConcurrentHashMap<>();

  private record Mark(LivingRef target, long until, Rgb color) {
  }

  public SiegeFlask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tnt_minecart"));
    setInterval(TICK_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return !marks.isEmpty();
  }

  @Override
  public void unregister() {
    marks.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0 && !BrewHits.harmfulHits(this, e).isEmpty()) {
      fire(thrower, null, e.potion().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    UUID brewer = Brews.cloudBrewer(e.cloud());
    PlayerRef thrower = brewer != null && e.source() instanceof PlayerRef source && source.uuid().equals(brewer) ? source : null;
    if (thrower != null && !e.isCancelled() && getActiveLevel(thrower) > 0 && !BrewHits.harmfulHits(this, e).isEmpty()) {
      fire(thrower, null, e.cloud().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    PotionSplashEvent splash = context(PotionSplashEvent.class);
    AreaEffectCloudApplyEvent cloud = context(AreaEffectCloudApplyEvent.class);
    List<LivingRef> hits = splash != null ? BrewHits.harmfulHits(this, splash) : cloud == null ? List.of() : BrewHits.harmfulHits(this, cloud);
    List<EffectInstance> effects = splash != null ? splash.effects() : cloud == null ? List.of() : cloud.customEffects();
    Rgb color = BrewFx.color(effects);
    long until = AdaptApi.clock().millis() + byLevel(getConfig().markMillisByLevel, use.level());
    double reach = byLevel(getConfig().reachByLevel, use.level());
    boolean marked = false;
    for (LivingRef target : hits) {
      MinionTargeting.Candidate candidate = MinionTargeting.captureOwned(owner.uuid(), target);
      if (candidate == null || !MinionTargeting.canDamageOwned(this, owner, candidate)) {
        continue;
      }
      marks.computeIfAbsent(owner.uuid(), (UUID ignored) -> new ConcurrentHashMap<>()).put(target.uuid(), new Mark(target, until, color));
      marked = true;
      play(owner, target.location().add(0D, target.height() * 0.5D, 0D), "mark", color, target.width(), target.height());
      send(owner, target, until, reach, color);
    }
    return marked ? Outcome.QUIET : Outcome.MISSED;
  }

  /** Orders every fighting golem of {@code owner} within {@code reach} of {@code target} at it until {@code until}. */
  private void send(PlayerRef owner, LivingRef target, long until, double reach, Rgb color) {
    for (GolemHandle golem : OwnedGolems.within(owner, target.location(), reach,
        (GolemHandle handle) -> handle.body().fights() && GolemCombat.enabled(handle))) {
      Optional<GolemBrain> brain = GolemancyRuntime.brain(golem.entity());
      if (brain.isPresent()) {
        brain.get().command(target, until);
        MobRef body = golem.entity();
        play(owner, body.location().add(0D, body.height() * 0.8D, 0D), "eyes", color, body.width(), body.height());
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (marks.isEmpty() || e.damage() <= 0D || !(e instanceof EntityDamageByEntityEvent hit) || e.entity() instanceof PlayerRef) {
      return;
    }
    EntityRef attacker = hit.damager();
    UUID owner = GolemancyRuntime.handle(attacker).map(GolemHandle::owner).orElse(null);
    Map<UUID, Mark> ownerMarks = owner == null ? null : marks.get(owner);
    Mark mark = ownerMarks == null ? null : ownerMarks.get(e.entity().uuid());
    PlayerRef player = mark == null ? null : AdaptApi.platform().host().player(owner);
    int level = player == null ? 0 : getActiveLevel(player);
    if (level > 0 && mark.until() > AdaptApi.clock().millis()) {
      e.setDamage(e.damage() * (1D + byLevel(getConfig().bonusByLevel, level)));
    }
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    for (Map.Entry<UUID, Map<UUID, Mark>> owned : marks.entrySet()) {
      owned.getValue().values().removeIf((Mark mark) -> now >= mark.until() || !mark.target().isValid() || mark.target().isDead());
      if (owned.getValue().isEmpty()) {
        marks.remove(owned.getKey(), owned.getValue());
      }
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      Map<UUID, Mark> own = player == null ? null : marks.get(player.uuid());
      if (own != null) {
        AdaptApi.scheduler().runEntity(player, () -> redraw(player, own));
      }
    }
  }

  private void redraw(PlayerRef owner, Map<UUID, Mark> own) {
    for (Mark mark : own.values()) {
      LivingRef target = mark.target();
      play(owner, target.location().add(0D, target.height() * 0.5D, 0D), "held", mark.color(), target.width(), target.height());
    }
  }

  /** Whether {@code owner} has {@code target} marked right now. */
  boolean marked(UUID owner, UUID target) {
    Map<UUID, Mark> own = marks.get(owner);
    Mark mark = own == null ? null : own.get(target);
    return mark != null && mark.until() > AdaptApi.clock().millis();
  }

  private void play(PlayerRef owner, Loc at, String kind, Rgb color, double width, double height) {
    FxArgs args = FxArgs.builder().text("kind", kind).color("potion", color).number("width", width).number("height", height).build();
    cue(at, new FxCue(BrewingDeclarations.Cues.SIEGE_FLASK, args), FxPriority.TRANSITION, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> {
          fallback.particle(Particles.dust(color, 0.8F), 4, width * 0.4D, height * 0.3D, width * 0.4D, 0D, 0D);
          if ("eyes".equals(kind)) {
            fallback.sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.5F, 0.8F);
          }
        });
  }

  @ConfigDescription("Creatures your harmful splash hits are marked; your fighting golems nearby attack them and hit harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a creature stays marked, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values keep golems on the target longer.")
    long[] markMillisByLevel = {10_000L, 12_000L, 15_000L};
    @ConfigDoc(value = "How far from a marked creature a golem still answers, in blocks, at levels 1, 2 and 3.", impact = "Higher values pull in golems from farther.")
    double[] reachByLevel = {24D, 32D, 48D};
    @ConfigDoc(value = "Share of extra damage golems deal to a marked creature, at levels 1, 2 and 3. Players take no extra.", impact = "Higher values make golems hit marked creatures harder.")
    double[] bonusByLevel = {0.25D, 0.4D, 0.5D};
  }
}
