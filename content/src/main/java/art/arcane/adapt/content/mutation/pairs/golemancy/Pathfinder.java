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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryInsight;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryKeenEye;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.adaptation.golemancy.GolemOverseer;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Golemancy leading Discovery, first ability: Sic at a far block surveys the spot at once, naming the creatures,
 * spawners, unopened loot and the nearest structure there for you alone, and sends your nearest following golem to hold
 * it as a lookout that keeps the survey fresh until you call it back.
 */
public final class Pathfinder extends PairAbility<Pathfinder.Config> {
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/golemancy_pathfinder"), 430);
  private static final Rgb HOSTILE = new Rgb(255, 85, 85);
  private static final Rgb MOB = SkillMaterial.DISCOVERY_GLINT;
  private static final Rgb LOOT = SkillMaterial.DISCOVERY_BRASS;
  private static final Id SPEED = Id.minecraft("speed");
  private static final int TICKS_PER_SECOND = 20;
  private static final long TICK_MILLIS = 50L;

  private final Map<UUID, Lookout> lookouts = new ConcurrentHashMap<>();
  private final BiConsumer<PlayerRef, BlockRef> sicBlock = this::sicked;

  public Pathfinder(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("recovery_compass"));
    requires(DiscoveryInsight.ID, DiscoveryKeenEye.ID, DiscoverySixthSense.ID);
    setInterval(500);
  }

  @Override
  protected void onRuntimeActivated() {
    GolemOverseer.clearSicBlock(sicBlock);
    GolemOverseer.onSicBlock(sicBlock);
  }

  @Override
  public void unregister() {
    GolemOverseer.clearSicBlock(sicBlock);
    for (Lookout lookout : List.copyOf(lookouts.values())) {
      end(lookout);
    }
    MarkPort.current().clearChannel(getId().toString());
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return !lookouts.isEmpty() || super.hasTickDemand();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().surveyRadiusByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  /** Called when Sic is sent at a block with no creature in the look. */
  void sicked(PlayerRef player, BlockRef block) {
    if (!isEnabled() || !SurveyKit.online(player) || getActiveLevel(player) <= 0 || !block.world().equals(player.world())) {
      return;
    }
    fire(player, null, block.location(), false, new Target(block));
  }

  @Override
  public Outcome run(BlockUse use) {
    Target target = context(Target.class);
    PlayerRef player = use.player();
    int level = use.level();
    if (target == null) {
      return Outcome.MISSED;
    }
    BlockRef block = target.block();
    Loc spot = block.location().add(0.5D, 1D, 0.5D);
    double range = byLevel(getConfig().rangeByLevel, level);
    if (spot.distanceSquared(player.location()) > range * range || !block.world().isChunkLoaded(block.x() >> 4, block.z() >> 4)) {
      return Outcome.MISSED;
    }
    end(lookouts.get(player.uuid()));
    MarkPort.current().clearViewer(getId().toString(), player.uuid());
    int ticks = getConfig().surveySeconds * TICKS_PER_SECOND;
    double radius = byLevel(getConfig().surveyRadiusByLevel, level);
    int shown = survey(player, spot, radius, ticks, true);
    name(player, spot);
    dispatch(player, spot);
    addStat(player, "golemancy.pathfinder.surveys", 1);
    addStat(player, "golemancy.pathfinder.revealed", shown);
    show(player, spot, radius);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  /**
   * Marks the creatures, spawners and unopened loot within {@code radius} of {@code center} for {@code player}, spread over
   * the configured ticks. Returns how many it marked.
   */
  private int survey(PlayerRef player, Loc center, double radius, int ticks, boolean readout) {
    List<LivingRef> mobs = SurveyKit.creatures(center, radius, getConfig().maxMobs);
    List<BlockRef> blocks = KeenEyeScan.scanAround(player, center, radius, getConfig().maxBlocks, SurveyKit::shows);
    int total = mobs.size() + blocks.size();
    int index = 0;
    LivingRef nearestHostile = null;
    for (LivingRef mob : mobs) {
      if (SurveyKit.hostile(mob) && (nearestHostile == null || closer(mob, nearestHostile, center))) {
        nearestHostile = mob;
      }
      reveal(player, mob, ticks, delay(index++, total));
    }
    for (BlockRef block : blocks) {
      reveal(player, block, ticks, delay(index++, total));
    }
    if (readout && nearestHostile != null && !MarkPort.current().renders(player)) {
      HudStatus.show(player, SurveyKit.readout(player, nearestHostile));
    }
    return total;
  }

  private static boolean closer(LivingRef a, LivingRef b, Loc center) {
    return a.location().distanceSquared(center) < b.location().distanceSquared(center);
  }

  private int delay(int index, int total) {
    return total <= 0 ? 0 : index * getConfig().spreadTicks / total;
  }

  private void reveal(PlayerRef player, LivingRef mob, int ticks, int delay) {
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && mob.isValid() && !mob.isDead()) {
        SurveyKit.mark(this, LAYER, player, mob, SurveyKit.hostile(mob) ? HOSTILE : MOB, Math.max(1, ticks - delay));
      }
    }, delay);
  }

  private void reveal(PlayerRef player, BlockRef block, int ticks, int delay) {
    Rgb color = SurveyKit.spawner(block) ? HOSTILE : LOOT;
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!player.isOnline()) {
        return;
      }
      int left = Math.max(1, ticks - delay);
      MarkPort marks = MarkPort.current();
      Loc corner = new Loc(block.world(), block.x(), block.y(), block.z());
      if (!marks.renders(player) || !marks.box(getId().toString(), "block-" + block.x() + ":" + block.y() + ":" + block.z(),
          player, corner, new Vec3(1D, 1D, 1D), MarkStyle.outline(color).seenThroughWalls(), left)) {
        KeenEyeScan.glimmer(this, player, block, color, left);
      }
    }, delay);
  }

  /** Sixth Sense's nearest structure to the point, named on the HUD with its distance and direction from you. */
  private void name(PlayerRef player, Loc spot) {
    DiscoverySixthSense sense = PairAbility.owned(DiscoverySixthSense.ID, DiscoverySixthSense.class);
    if (sense == null) {
      return;
    }
    double reach = getConfig().structureRadius;
    sense.nearestStructure(player, spot, (DiscoverySixthSense.@Nullable LocatedStructure found) -> {
      if (found == null || found.distance() > reach || !player.isOnline() || !found.worldId().equals(player.world().uid())) {
        return;
      }
      Vec3 offset = new Vec3(found.x() - player.location().x(), 0D, found.z() - player.location().z());
      HudStatus.ambient(player, this, TextFormat.GOLD + found.name() + TextFormat.DARK_GRAY + " | " + TextFormat.YELLOW
          + Format.f(offset.length(), 0) + " " + SurveyKit.direction(offset));
    });
  }

  /** Sends the nearest following golem to hold the spot. */
  private void dispatch(PlayerRef player, Loc spot) {
    GolemHandle golem = Golems.nearest(Golems.near(player, getConfig().golemRadius,
        (GolemHandle h) -> h.state().mode() == GolemMode.FOLLOW), player.location());
    if (golem == null) {
      return;
    }
    long now = System.currentTimeMillis();
    Lookout lookout = new Lookout(player.uuid(), golem, spot, now + getConfig().lookoutSeconds * 1000L,
        now + getConfig().refreshTicks * TICK_MILLIS);
    lookouts.put(player.uuid(), lookout);
    send(lookout);
  }

  /** Points the lookout's golem at its spot at Speed II, holding its brain off the way back to you. */
  private void send(Lookout lookout) {
    MobRef body = lookout.golem().entity();
    AdaptApi.scheduler().runEntity(body, () -> {
      GolemancyRuntime.brain(body).ifPresent((GolemBrain brain) -> brain.holdNavigation(true));
      body.addEffect(EffectInstance.of(SPEED, getConfig().refreshTicks + TICKS_PER_SECOND, getConfig().speedAmplifier));
      body.pathTo(lookout.spot(), getConfig().walkSpeed);
    });
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (Lookout lookout : List.copyOf(lookouts.values())) {
      if (now < lookout.nextRefresh()) {
        continue;
      }
      lookout.refreshAt(now + getConfig().refreshTicks * TICK_MILLIS);
      PlayerRef owner = AdaptApi.platform().host().player(lookout.owner());
      if (owner == null) {
        end(lookout);
        continue;
      }
      AdaptApi.scheduler().runEntity(owner, () -> refresh(owner, lookout));
    }
  }

  void refresh(PlayerRef owner, Lookout lookout) {
    MobRef body = lookout.golem().entity();
    int level = getActiveLevel(owner);
    if (lookouts.get(owner.uuid()) != lookout) {
      return;
    }
    if (level <= 0 || !owner.isOnline() || System.currentTimeMillis() >= lookout.endsAt() || lookout.golem().isRetired()
        || lookout.golem().isDormant() || !body.isValid() || body.isDead() || lookout.golem().state().mode() != GolemMode.FOLLOW
        || !body.world().equals(owner.world())
        || body.location().distanceSquared(owner.location()) <= getConfig().recallRadius * getConfig().recallRadius) {
      end(lookout);
      return;
    }
    Loc at = body.location();
    if (at.distanceSquared(lookout.spot()) > getConfig().arriveRadius * getConfig().arriveRadius) {
      send(lookout);
    }
    survey(owner, at, byLevel(getConfig().surveyRadiusByLevel, level), getConfig().refreshTicks + getConfig().refreshOverlapTicks,
        false);
  }

  /** Calls the owner's lookout back: it stops refreshing and its golem goes back to following. */
  public void recall(PlayerRef owner) {
    end(lookouts.get(owner.uuid()));
  }

  /** Whether the owner has a lookout standing. */
  boolean watching(PlayerRef owner) {
    return lookouts.containsKey(owner.uuid());
  }

  private void end(@Nullable Lookout lookout) {
    if (lookout == null || !lookouts.remove(lookout.owner(), lookout)) {
      return;
    }
    MobRef body = lookout.golem().entity();
    AdaptApi.scheduler().runEntity(body, () -> {
      GolemancyRuntime.brain(body).ifPresent((GolemBrain brain) -> brain.holdNavigation(false));
      body.stopPathing();
    });
  }

  /** The ring of map ink at the point, for you alone. */
  private void show(PlayerRef player, Loc spot, double radius) {
    cue(spot, new FxCue(GolemancyDeclarations.CUE_PATHFINDER, FxArgs.builder().number("radius", Math.min(radius, getConfig().ringRadiusCap)).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .ring(Particles.dust(SkillMaterial.DISCOVERY_BRASS, 0.6F), 1.2D, 12, 0D)
            .sound(Id.minecraft("item.spyglass.use"), 0.7F, 1.0F));
  }

  private record Target(BlockRef block) {
  }

  /** One golem holding one spot for its owner. */
  static final class Lookout {
    private final UUID owner;
    private final GolemHandle golem;
    private final Loc spot;
    private final long endsAt;
    private volatile long nextRefresh;

    private Lookout(UUID owner, GolemHandle golem, Loc spot, long endsAt, long firstRefresh) {
      this.owner = owner;
      this.golem = golem;
      this.spot = spot;
      this.endsAt = endsAt;
      this.nextRefresh = firstRefresh;
    }

    UUID owner() {
      return owner;
    }

    GolemHandle golem() {
      return golem;
    }

    Loc spot() {
      return spot;
    }

    long endsAt() {
      return endsAt;
    }

    long nextRefresh() {
      return nextRefresh;
    }

    void refreshAt(long when) {
      nextRefresh = when;
    }
  }

  @ConfigDescription("Send Sic at a far block to survey it at once, and a golem goes to hold the spot as a lookout.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks away the target block may be at levels 1, 2 and 3. Sic's own range limits it further.", impact = "Higher values survey farther spots.")
    double[] rangeByLevel = {64D, 96D, 128D};
    @ConfigDoc(value = "Blocks around the target the survey covers at levels 1, 2 and 3.", impact = "Higher values read a bigger room from one Sic.")
    double[] surveyRadiusByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Seconds each outline and readout stays up.", impact = "Higher values give more time to plan the way in.")
    int surveySeconds = 20;
    @ConfigDoc(value = "Blocks around the target within which the nearest structure is named.", impact = "Higher values name structures farther from the point.")
    double structureRadius = 48D;
    @ConfigDoc(value = "Most creatures marked by one survey.", impact = "Higher values show a crowded cave in full, at more cost.")
    int maxMobs = 48;
    @ConfigDoc(value = "Most blocks outlined by one survey.", impact = "Higher values show more loot in a dense structure, at more cost.")
    int maxBlocks = 32;
    @ConfigDoc(value = "Ticks the outlines of one survey are spread over.", impact = "Higher values smooth the cost of a big survey.")
    int spreadTicks = 10;
    @ConfigDoc(value = "Blocks from you within which a following golem answers.", impact = "Higher values send golems from farther away.")
    double golemRadius = 32D;
    @ConfigDoc(value = "Seconds the lookout holds the spot.", impact = "Higher values keep watch longer.")
    int lookoutSeconds = 60;
    @ConfigDoc(value = "Ticks between the lookout's refreshes of the survey around itself.", impact = "Lower values keep the survey fresher.")
    int refreshTicks = 40;
    @ConfigDoc(value = "Extra ticks a refreshed outline outlasts the next refresh, so none flickers off.", impact = "Higher values overlap refreshes more.")
    int refreshOverlapTicks = 10;
    @ConfigDoc(value = "Speed amplifier of the golem's run to the spot; 1 is Speed II.", impact = "Higher values get it there sooner.")
    int speedAmplifier = 1;
    @ConfigDoc(value = "Path speed multiplier of the golem's run.", impact = "Higher values walk the path faster.")
    double walkSpeed = 1.2D;
    @ConfigDoc(value = "Blocks from the spot within which the golem counts as arrived.", impact = "Higher values stop the golem short of the spot.")
    double arriveRadius = 3D;
    @ConfigDoc(value = "Blocks from the lookout within which you call it back by walking up.", impact = "Higher values end the lookout sooner.")
    double recallRadius = 8D;
    @ConfigDoc(value = "Widest ring of the survey cue, in blocks.", impact = "Higher values draw a larger ring on a big survey.")
    double ringRadiusCap = 12D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
