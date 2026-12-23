package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryInsight;
import art.arcane.adapt.content.adaptation.discovery.SpeciesBank;
import art.arcane.adapt.content.adaptation.golemancy.GolemWorkMotion;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Discovery, third ability: a hostile creature that targets you from out of sight, or one of a
 * species you have studied, is read by Insight and shown through walls, and your nearest golem goes for it. Creepers
 * that target you are watched, and a golem shoves one that closes in; at level 3 their blasts hurt you less.
 */
public final class WatchfulFrames extends PairAbility<WatchfulFrames.Config> {
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/golemancy_watchful_frames"), 440);
  private static final Rgb FRAME = new Rgb(255, 85, 85);
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id CREEPER = Id.minecraft("creeper");
  private static final int TICKS_PER_SECOND = 20;
  /** Horizontal speed kept per tick by a creature in the air. */
  private static final double AIR_DRAG = 0.91D;

  private final Golems.Cooldowns alerts = new Golems.Cooldowns();
  private final Golems.Cooldowns shoves = new Golems.Cooldowns();
  /** Creepers that have targeted each owner, by owner and creeper. */
  private final Map<UUID, Map<UUID, LivingRef>> tracked = new ConcurrentHashMap<>();

  public WatchfulFrames(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
    requires(DiscoveryInsight.ID);
    setInterval(200);
  }

  @Override
  public void unregister() {
    alerts.clear();
    shoves.clear();
    tracked.clear();
    MarkPort.current().clearChannel(getId().toString());
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return !tracked.isEmpty() || super.hasTickDemand();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().glowSeconds * 1000L, 0), 2);
    statLore(v, onOff(level >= getConfig().creeperReductionLevel), 3);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef mob) || mob instanceof PlayerRef
        || mob.isDead() || !SurveyKit.hostile(mob) || getActiveLevel(player) <= 0 || !mob.world().equals(player.world())) {
      return;
    }
    if (CREEPER.equals(mob.type())) {
      tracked.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>()).put(mob.uuid(), mob);
    }
    double distance = mob.location().distance(player.location());
    Config c = getConfig();
    boolean ambush = distance <= c.maxRange && !SurveyKit.seen(player, mob, c.viewConeDegrees);
    boolean studied = distance <= c.studiedRange && SpeciesBank.has(player, mob.type());
    if (ambush || studied) {
      fire(player, mob, mob.location(), Mutations.farmed(player, mob));
    }
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.cause() != DamageCause.ENTITY_EXPLOSION
        && e.cause() != DamageCause.BLOCK_EXPLOSION) {
      return;
    }
    int level = getActiveLevel(player);
    Config c = getConfig();
    if (level < c.creeperReductionLevel || !CREEPER.equals(e.damager().type())
        || e.damager().location().distanceSquared(player.location()) > c.blastRadius * c.blastRadius) {
      return;
    }
    e.setDamage(e.damage() * (1D - c.creeperReduction));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    tracked.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef mob) || mob instanceof PlayerRef || mob.isDead()
        || !alerts.take(mob.uuid(), System.currentTimeMillis(), getConfig().perMobMillis)) {
      return Outcome.MISSED;
    }
    int ticks = getConfig().glowSeconds * TICKS_PER_SECOND;
    if (!SurveyKit.mark(this, LAYER, player, mob, FRAME, ticks)) {
      HudStatus.show(player, SurveyKit.readout(player, mob));
    }
    intercept(player, mob, use.level());
    addStat(player, "golemancy.watchful-frames.alerts", 1);
    show(player, mob);
    return Outcome.QUIET;
  }

  /** Sends the nearest following or guarding golem at {@code mob} at Speed II. */
  private void intercept(PlayerRef player, LivingRef mob, int level) {
    if (!TargetRules.harmable(this, player, mob)) {
      return;
    }
    GolemHandle golem = Golems.nearest(Golems.near(player, byLevel(getConfig().radiusByLevel, level),
        (GolemHandle h) -> h.state().mode() == GolemMode.FOLLOW || Golems.runs(h, GolemCoreType.GUARDIAN)), mob.location());
    if (golem == null) {
      return;
    }
    MobRef body = golem.entity();
    long until = System.currentTimeMillis() + getConfig().holdMillis;
    AdaptApi.scheduler().runEntity(body, () -> {
      GolemancyRuntime.brain(body).ifPresent((GolemBrain brain) -> brain.command(mob, until));
      body.setTarget(mob);
      body.addEffect(EffectInstance.of(SPEED, getConfig().speedTicks, getConfig().speedAmplifier));
    });
  }

  @Override
  public void onTick() {
    for (UUID owner : List.copyOf(tracked.keySet())) {
      PlayerRef player = AdaptApi.platform().host().player(owner);
      if (player == null) {
        tracked.remove(owner);
        continue;
      }
      AdaptApi.scheduler().runEntity(player, () -> poll(player));
    }
  }

  void poll(PlayerRef player) {
    Map<UUID, LivingRef> creepers = tracked.get(player.uuid());
    if (creepers == null) {
      return;
    }
    Config c = getConfig();
    if (getActiveLevel(player) <= 0) {
      tracked.remove(player.uuid());
      return;
    }
    long now = System.currentTimeMillis();
    for (LivingRef creeper : List.copyOf(creepers.values())) {
      if (!creeper.isValid() || creeper.isDead() || !creeper.world().equals(player.world())
          || creeper.location().distanceSquared(player.location()) > c.trackRadius * c.trackRadius) {
        creepers.remove(creeper.uuid());
        continue;
      }
      if (creeper.location().distanceSquared(player.location()) <= c.shoveTrigger * c.shoveTrigger
          && shoves.take(creeper.uuid(), now, c.shoveGapMillis)) {
        shove(player, creeper);
      }
    }
    if (creepers.isEmpty()) {
      tracked.remove(player.uuid(), creepers);
    }
  }

  /** The nearest golem beside the creeper throws it away from you. */
  private void shove(PlayerRef player, LivingRef creeper) {
    Config c = getConfig();
    GolemHandle golem = Golems.nearest(Golems.near(player.uuid(), creeper.location(), c.golemShoveRadius, (GolemHandle h) -> true),
        creeper.location());
    if (golem == null || !TargetRules.movable(player, creeper)) {
      return;
    }
    Vec3 away = creeper.location().position().subtract(player.location().position()).withY(0D);
    Vec3 push = away.lengthSquared() < 1.0E-6D ? creeper.location().position().subtract(golem.entity().location().position()).withY(0D) : away;
    double speed = c.shoveDistance * (1D - AIR_DRAG) / (1D - Math.pow(AIR_DRAG, c.shoveAirTicks));
    Vec3 velocity = push.lengthSquared() < 1.0E-6D ? new Vec3(0D, c.shoveLift, 0D) : push.normalize().multiply(speed).add(0D, c.shoveLift, 0D);
    MobRef body = golem.entity();
    AdaptApi.scheduler().runEntity(body, () -> GolemWorkMotion.swing(body, creeper.location()));
    AdaptApi.scheduler().runEntity(creeper, () -> creeper.setVelocity(velocity));
    addStat(player, "golemancy.watchful-frames.shoves", 1);
  }

  /** The frame that snaps onto the ambusher, for you alone. */
  private void show(PlayerRef player, LivingRef mob) {
    Loc at = mob.location().add(0D, mob.height() * 0.5D, 0D);
    cue(at, new FxCue(GolemancyDeclarations.CUE_WATCHFUL_FRAMES, FxArgs.builder().number("height", mob.height()).number("width", mob.width()).color("tint", FRAME).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.dust(FRAME, 0.7F), 6, 0D, 0.2D, 0D, 0.3D, 0D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, 1.2F));
  }

  @ConfigDescription("A mob that targets you from out of sight, or one you have studied, glows with its Insight readout and your golem goes for it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you within which a following or guarding golem answers at levels 1, 2 and 3.", impact = "Higher values bring golems from farther away.")
    double[] radiusByLevel = {16D, 20D, 24D};
    @ConfigDoc(value = "Seconds the creature stays outlined with its readout.", impact = "Higher values keep it shown longer.")
    int glowSeconds = 6;
    @ConfigDoc(value = "Blocks from you within which a creature that targets you from out of sight counts.", impact = "Higher values flag ambushers from farther away.")
    double maxRange = 48D;
    @ConfigDoc(value = "Blocks from you within which a studied species counts even in plain view.", impact = "Higher values flag studied species from farther away.")
    double studiedRange = 32D;
    @ConfigDoc(value = "Half angle of your view in degrees; a creature outside it counts as out of sight.", impact = "Higher values make fewer creatures count as ambushers.")
    double viewConeDegrees = 70D;
    @ConfigDoc(value = "Wait before the same creature is flagged again, in milliseconds.", impact = "Lower values flag it again sooner.")
    long perMobMillis = 10_000L;
    @ConfigDoc(value = "How long the golem keeps the creature as its target, in milliseconds.", impact = "Higher values keep the golem on it longer.")
    long holdMillis = 8_000L;
    @ConfigDoc(value = "Ticks the golem's Speed effect lasts.", impact = "Higher values keep it fast for longer.")
    int speedTicks = 60;
    @ConfigDoc(value = "Speed amplifier of the golem's charge; 1 is Speed II.", impact = "Higher values charge faster.")
    int speedAmplifier = 1;
    @ConfigDoc(value = "Blocks from you within which a creeper that targeted you stays watched.", impact = "Higher values watch creepers from farther away.")
    double trackRadius = 12D;
    @ConfigDoc(value = "Blocks from you at which a golem shoves a watched creeper.", impact = "Higher values shove creepers earlier.")
    double shoveTrigger = 4D;
    @ConfigDoc(value = "Blocks from the creeper within which a golem can shove it.", impact = "Higher values let farther golems help.")
    double golemShoveRadius = 8D;
    @ConfigDoc(value = "Blocks a shove throws the creeper.", impact = "Higher values throw it farther.")
    double shoveDistance = 4D;
    @ConfigDoc(value = "Ticks a shoved creeper is expected to stay in the air, which sets its speed.", impact = "Higher values give a slower, longer arc.")
    int shoveAirTicks = 12;
    @ConfigDoc(value = "Upward speed of a shove.", impact = "Higher values lift the creeper higher.")
    double shoveLift = 0.42D;
    @ConfigDoc(value = "Wait before the same creeper is shoved again, in milliseconds.", impact = "Lower values shove it again sooner.")
    long shoveGapMillis = 2_000L;
    @ConfigDoc(value = "Level from which creeper blasts hurt you less.", impact = "Lower values give the cut earlier.")
    int creeperReductionLevel = 3;
    @ConfigDoc(value = "Share of a creeper blast taken off, from 0 to 1.", impact = "Higher values soften blasts more.")
    double creeperReduction = 0.5D;
    @ConfigDoc(value = "Blocks from you within which a creeper blast is softened.", impact = "Higher values soften blasts from farther away.")
    double blastRadius = 6D;
  }
}
