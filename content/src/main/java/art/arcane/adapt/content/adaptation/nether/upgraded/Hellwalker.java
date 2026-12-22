package art.arcane.adapt.content.adaptation.nether.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.nether.NetherAshGuard;
import art.arcane.adapt.content.adaptation.nether.NetherAshwalker;
import art.arcane.adapt.content.adaptation.nether.NetherFireFizzle;
import art.arcane.adapt.content.adaptation.nether.NetherLavaStride;
import art.arcane.adapt.content.adaptation.nether.NetherLavaSwim;
import art.arcane.adapt.content.adaptation.nether.NetherLavaWalk;
import art.arcane.adapt.content.adaptation.nether.NetherLavaWalker;
import art.arcane.adapt.content.adaptation.nether.NetherSoulStride;
import art.arcane.adapt.content.adaptation.seaborrne.PredictedMotion;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lava Walker, Fire Resistance, Ashwalker and Soul Strider fused: strides carry you over Nether lava, fire, magma and
 * campfire burns are ignored outright, and soul sand and soul soil no longer slow you. In any lava you burn no longer and
 * swim at a share of water speed for hunger over time, and from level 2 items you drop near lava float for a while.
 */
public class Hellwalker extends SkillUpgrade<Hellwalker.Config> {
  public static final Id ID = Id.adapt("nether/upgrade/hellwalker");
  public static final Id SURFACE = ID;

  private static final long SWIM_PUSH_GAP_MILLIS = 100L;
  private static final Id SOUL_STEP = Id.minecraft("block.soul_sand.step");
  private static final int FLOAT_LAVA_RADIUS = 2;
  private final NetherFireFizzle fizzle = new NetherFireFizzle(this, cooldowns());
  private final Cooldowns strideCooldowns = cooldowns();
  private final Cooldowns swimPushes = cooldowns();
  private final Map<UUID, Long> lavaMillis = playerState();
  private final Map<UUID, Boolean> warded = playerState();
  private final Map<UUID, Long> lavaBlocks = playerState();
  private final Set<UUID> floating = ConcurrentHashMap.newKeySet();
  private Boolean soulSupported;

  public Hellwalker() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("magma_block"));
    setInterval(1000);
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, NetherLavaWalker.SNEAK_DROP);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    NetherSoulStride.release(this, player.player());
    AdaptAttributeService.get().removeAll(player.player(), getId().toString());
    leaveLava(player.player());
    if (getActiveLevel(player.player()) <= 0) {
      NetherLavaWalk.hold(player.player(), SURFACE, false);
    }
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (player != null && getActiveLevel(player) <= 0) {
      NetherLavaWalk.hold(player, SURFACE, false);
    }
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile adaptPlayer : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = adaptPlayer.player();
      withPlayerThread(player, () -> soak(player, getInterval()));
    }
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getStride(level), 0), 1);
    statLore(v, Format.pc(getSoulSpeedBonus(level), 0), 2);
    statLore(v, TextFormat.YELLOW, "* ", getConfig().hungerPerStride, 3);
    statLore(v, Format.pc(getSwimShare(level), 0), 4);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getConfig().lavaMillisPerHunger, 0), 5);
    if (level >= getConfig().itemFloatLevel) {
      statLore(v, Format.duration(getConfig().itemFloatTicks * 50D, 0), 6);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (NetherLavaWalk.available() && getActiveLevel(p) <= 0) {
      NetherLavaWalk.hold(p, SURFACE, false);
      return;
    }
    withActiveLevel(p, e, (int level) -> {
      Loc to = e.to();
      if (to != null && soulSupported()) {
        soulStride(p, e.from(), to, level);
      }
      if (PredictedMotion.available() || NetherLavaWalk.available()) {
        predictedLava(p, e.from(), to, level);
        return;
      }
      if (swimming(p) && to != null) {
        swim(p, e.from(), to, level);
      } else if (NetherLavaStride.canStride(p) && NetherLavaStride.onLava(p)) {
        lavaStride(p, level);
      }
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDropItemEvent e) {
    PlayerRef p = e.player();
    withActiveLevel(p, (int level) -> {
      if (level >= getConfig().itemFloatLevel && NetherLavaSwim.lavaNear(p, FLOAT_LAVA_RADIUS)) {
        ItemEntityRef dropped = e.itemDrop();
        UUID item = dropped.uuid();
        floating.add(item);
        // Paper fires the drop before the item joins the world, so the float starts a tick later.
        if (!AdaptApi.scheduler().runEntity(p,
            () -> NetherLavaSwim.buoy(dropped, getConfig().itemFloatTicks - 1, () -> floating.remove(item)), 1)) {
          floating.remove(item);
        }
      }
    });
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      if (e.entity() instanceof ItemEntityRef && floating.contains(e.entity().uuid())) {
        e.setCancelled(true);
      }
      return;
    }

    withActiveLevel(p, e, (int level) -> {
      if (NetherAshwalker.isMagmaDamage(e)) {
        NetherAshGuard.negate(this, p, e, true, 0F);
      } else if (NetherAshwalker.isCampfireDamage(e.cause())) {
        NetherAshGuard.negate(this, p, e, false, 0F);
      } else if (e.cause() == DamageCause.LAVA) {
        if (p.foodLevel() > 0) {
          e.setCancelled(true);
          soak(p, 0L);
        } else {
          NetherLavaStride.hungry(p);
        }
      } else if (NetherFireFizzle.isBurn(e.cause())) {
        e.setCancelled(true);
        fizzle.play(p);
      }
    });
  }

  /** Whether the player holds Hellwalker and it may act for them now. */
  public boolean active(PlayerRef p) {
    return isEnabled() && getActiveLevel(p) > 0;
  }

  /** Lava swum with real fluid movement and walked as a surface, on a platform that predicts both. */
  private void predictedLava(PlayerRef p, Loc from, Loc to, int level) {
    PredictedMotion.sync(p, NetherDeclarations.Kernels.LAVA_SWIM, new MotionTuning(level, Map.of(
        "speed", getConfig().waterSwimSpeed * getSwimShare(level), "sprint", getConfig().sprintSwimFactor,
        "buoyancy", getConfig().lavaBuoyancy)));
    boolean walk = NetherLavaStride.canStride(p) && !(preferenceEnabled(p, NetherLavaWalker.SNEAK_DROP) && NetherLavaWalker.dropping(p))
        && !NetherLavaSwim.eyesInLava(p);
    boolean held = NetherLavaWalk.hold(p, SURFACE, walk);
    boolean walking = held && NetherLavaWalk.walking(p, SURFACE);
    NetherLavaWalk.footing(this, p, SURFACE, walking);
    if (!walking || to == null) {
      return;
    }
    int blocks = NetherLavaWalk.walk(p, SURFACE, from, to);
    if (blocks <= 0) {
      return;
    }
    long walked = lavaBlocks.merge(p.uuid(), (long) blocks, Long::sum);
    if (walked >= getConfig().blocksPerHunger) {
      lavaBlocks.put(p.uuid(), walked - getConfig().blocksPerHunger);
      p.setFoodLevel(Math.max(0, p.foodLevel() - getConfig().hungerPerStride));
    }
    p.setFireTicks(0);
    NetherLavaWalk.step(this, p);
  }

  private void soulStride(PlayerRef p, Loc from, Loc to, int level) {
    if (p.isFlying() || p.isGliding() || p.vehicle() != null) {
      return;
    }
    if (!NetherSoulStride.onSoul(to)) {
      NetherSoulStride.release(this, p);
      return;
    }

    double dx = to.x() - from.x();
    double dz = to.z() - from.z();
    if (Math.sqrt((dx * dx) + (dz * dz)) < 0.02D
        || !NetherSoulStride.refresh(this, p, true, getSoulSpeedBonus(level), System.currentTimeMillis())) {
      return;
    }
    Fx.cue(this, p.location(), new FxCue(NetherDeclarations.Cues.HELLWALKER_SOUL_STEP, FxArgs.builder()
            .number("yaw", p.location().yaw()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
        .particle(Particles.SOUL_FIRE_FLAME, 2, 0D, 0.05D, 0D, 0.12D, 0.0D)
        .particle(Particles.SOUL, 1, 0D, 0.1D, 0D, 0.05D, 0.02D)
        .sound(SOUL_STEP, 0.35F, 1.0F));
  }

  private void lavaStride(PlayerRef p, int level) {
    long cooldownMillis = getStrideCooldownMillis(level);
    if (!strideCooldowns.isReady(p.uuid(), cooldownMillis)) {
      return;
    }
    strideCooldowns.mark(p.uuid());
    NetherLavaStride.stride(this, p, getStride(level), getConfig().hungerPerStride, getConfig().fireResistTicks);
  }

  /** Shields a player in lava, charging hunger for every {@code lavaMillisPerHunger} spent there; {@code millis} is the time to add. */
  private void soak(PlayerRef p, long millis) {
    if (!p.isOnline() || getActiveLevel(p) <= 0 || !NetherLavaSwim.inLava(p)) {
      leaveLava(p);
      return;
    }
    if (p.foodLevel() <= 0) {
      return;
    }
    long spent = lavaMillis.getOrDefault(p.uuid(), 0L) + millis;
    if (spent >= getConfig().lavaMillisPerHunger) {
      spent -= getConfig().lavaMillisPerHunger;
      p.setFoodLevel(Math.max(0, p.foodLevel() - 1));
    }
    lavaMillis.put(p.uuid(), spent);
    p.setFireTicks(0);
    if (NetherLavaSwim.shield(p)) {
      warded.put(p.uuid(), Boolean.TRUE);
    }
  }

  private void leaveLava(PlayerRef p) {
    if (lavaMillis.remove(p.uuid()) != null && warded.remove(p.uuid()) != null) {
      NetherLavaSwim.clearLavaWard(p, NetherLavaSwim.WARD_TICKS);
    }
  }

  private boolean swimming(PlayerRef p) {
    if (p.isFlying() || p.vehicle() != null || p.foodLevel() <= 0 || !NetherLavaSwim.inLava(p)) {
      return false;
    }
    return NetherLavaSwim.eyesInLava(p);
  }

  private void swim(PlayerRef p, Loc from, Loc to, int level) {
    if (!swimPushes.isReady(p.uuid(), SWIM_PUSH_GAP_MILLIS)) {
      return;
    }
    Vec3 push = NetherLavaSwim.swimVelocity(from, to, p.velocity(), getConfig().waterSwimSpeed * getSwimShare(level));
    if (push != null) {
      swimPushes.mark(p.uuid());
      p.setVelocity(push);
      p.setFallDistance(0);
    }
  }

  private boolean soulSupported() {
    if (soulSupported == null) {
      soulSupported = PlatformNeed.usable(List.of(NetherSoulStride.NEED));
    }
    return soulSupported;
  }

  double getStride(int level) {
    return getConfig().strideBase + (level * getConfig().stridePerLevel);
  }

  double getSoulSpeedBonus(int level) {
    return level * getConfig().soulSpeedBonusPerLevel;
  }

  double getSwimShare(int level) {
    return Math.min(1D, getConfig().swimShareBase + (level * getConfig().swimSharePerLevel));
  }

  long getStrideCooldownMillis(int level) {
    return (long) Math.max(getConfig().minimumStrideCooldownMillis,
        getConfig().strideCooldownMillisBase - (level * getConfig().strideCooldownMillisPerLevel));
  }

  @ConfigDescription("Stride over Nether lava, ignore fire, magma and campfires, and cross soul sand at full speed.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Lava stride push before level scaling.", impact = "Higher values carry you further across lava with each stride.")
    double strideBase = 0.45;
    @ConfigDoc(value = "Lava stride push added per level.", impact = "Higher values reward higher levels more.")
    double stridePerLevel = 0.15;
    @ConfigDoc(value = "Time between two lava strides before level scaling, in milliseconds.", impact = "Lower values keep you moving more smoothly.")
    double strideCooldownMillisBase = 500;
    @ConfigDoc(value = "Time between strides removed per level, in milliseconds.", impact = "Higher values make higher levels stride more often.")
    double strideCooldownMillisPerLevel = 100;
    @ConfigDoc(value = "Shortest time between two lava strides at any level, in milliseconds.", impact = "Lower values allow faster lava crossings.")
    double minimumStrideCooldownMillis = 150;
    @ConfigDoc(value = "Hunger points each lava stride costs.", impact = "Higher values make lava crossings drain food faster.")
    int hungerPerStride = 1;
    @ConfigDoc(value = "Fire resistance granted by each lava stride, in ticks.", impact = "Higher values keep you safe longer after leaving the lava.")
    int fireResistTicks = 100;
    @ConfigDoc(value = "Movement speed bonus on soul sand and soul soil per level, as a fraction.", impact = "Higher values make soul ground faster than normal ground.")
    double soulSpeedBonusPerLevel = 0.10;
    @ConfigDoc(value = "Water swim speed that lava swimming is measured against, in blocks per tick.", impact = "Higher values make lava swimming faster at every level.")
    double waterSwimSpeed = 0.2;
    @ConfigDoc(value = "Share of water swim speed in lava before level scaling.", impact = "Higher values swim faster through lava.")
    double swimShareBase = 0.4;
    @ConfigDoc(value = "Share of water swim speed added per level.", impact = "Higher values reward higher levels more.")
    double swimSharePerLevel = 0.2;
    @ConfigDoc(value = "Time in lava that costs one hunger point, in milliseconds.", impact = "Lower values make lava swims drain food faster.")
    long lavaMillisPerHunger = 10000;
    @ConfigDoc(value = "Level from which items you drop near lava float instead of burning.", impact = "Higher values unlock floating items later.")
    int itemFloatLevel = 2;
    @ConfigDoc(value = "How long a dropped item floats in lava before it can burn, in ticks.", impact = "Higher values give more time to pick items back up.")
    int itemFloatTicks = 100;
    @ConfigDoc(value = "Blocks walked on solid lava for each hunger charge, where lava can be made solid underfoot.", impact = "Higher values make long lava walks cheaper.")
    int blocksPerHunger = 8;
    @ConfigDoc(value = "How much faster a predicted sprint-swim through lava is than a plain swim.", impact = "Higher values make sprint-swimming in lava faster.")
    double sprintSwimFactor = 1.6;
    @ConfigDoc(value = "Share of gravity a predicted lava swimmer keeps, from 0 to 1.", impact = "Lower values keep swimmers afloat more easily.")
    double lavaBuoyancy = 0.15;
  }
}
