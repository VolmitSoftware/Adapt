package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.nether.NetherFireSources;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Agility, third ability: heat rising from lava, fire, magma or a lit campfire lifts you. While you are
 * in the air within the column above one, your mid-air charges come back every so often and you fall slowly. A short
 * column under the player is read a few times a second while they are airborne.
 */
public final class Thermals extends PairAbility<Thermals.Config> {
  private static final String SLOT = "thermals";
  private static final Id BREEZE_WIND = Id.minecraft("entity.breeze.wind_burst");
  private static final List<PlatformNeed> NATIVE_GRAVITY = List.of(PlatformNeed.nativeAttribute(Attributes.GRAVITY));

  private final Map<UUID, Rise> rising = new ConcurrentHashMap<>();

  public Thermals(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("campfire"));
    needs(PlatformNeed.partialAttribute(Attributes.GRAVITY, "no slow fall over heat"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().columnHeightByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().refillMillisByLevel, level), 2), 2);
    statLore(v, Format.pc(byLevel(getConfig().gravityCutByLevel, level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!rising.containsKey(player.uuid()) && airborne(player) && getActiveLevel(player) > 0) {
      start(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stop(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    stop(e.player());
  }

  @Override
  public void unregister() {
    for (Rise rise : List.copyOf(rising.values())) {
      stop(rise.owner);
    }
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!refill(player)) {
      return Outcome.MISSED;
    }
    Integer depth = context(Integer.class);
    int below = depth == null ? 0 : depth;
    cue(player, new FxCue(NetherDeclarations.Cues.THERMALS, FxArgs.builder()
            .integer("depth", below)
            .build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> rise(player, below, fallback));
    return Outcome.QUIET;
  }

  private void start(PlayerRef player) {
    Rise rise = new Rise(player, player.location());
    if (rising.putIfAbsent(player.uuid(), rise) != null) {
      return;
    }
    long period = Math.max(1L, getConfig().checkTicks);
    rise.task = AdaptApi.scheduler().repeatEntity(player, () -> tick(rise), period, period,
        () -> rising.remove(player.uuid(), rise));
  }

  private void stop(PlayerRef player) {
    Rise rise = rising.remove(player.uuid());
    if (rise == null) {
      return;
    }
    rise.end();
    if (rise.lifted) {
      AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.GRAVITY);
    }
  }

  private void tick(Rise rise) {
    PlayerRef player = rise.owner;
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isOnline() || !airborne(player) || !player.location().sameWorld(rise.world)) {
      stop(player);
      return;
    }
    int period = Math.max(1, getConfig().checkTicks);
    int depth = heatDepth(player, byLevel(getConfig().columnHeightByLevel, level));
    if (depth < 0) {
      rise.heated = 0;
      lower(rise);
      return;
    }
    lift(rise, level, period);
    rise.heated += period;
    if (rise.heated >= Math.max(1L, byLevel(getConfig().refillMillisByLevel, level) / 50L)) {
      rise.heated = 0;
      fire(player, null, player.location(), false, depth);
    }
  }

  /** Cuts the owner's gravity while over heat, where the server has the real gravity attribute. */
  private void lift(Rise rise, int level, int period) {
    if (!PlatformNeed.usable(NATIVE_GRAVITY)) {
      return;
    }
    rise.lifted = true;
    AdaptAttributeService.get().applyTimed(rise.owner, getId().toString(), SLOT, Attributes.GRAVITY,
        -byLevel(getConfig().gravityCutByLevel, level), AttributeOperation.ADD_MULTIPLIED_TOTAL, period * 2L + 1L);
  }

  private void lower(Rise rise) {
    if (rise.lifted) {
      rise.lifted = false;
      AdaptAttributeService.get().remove(rise.owner, getId().toString(), SLOT, Attributes.GRAVITY);
    }
  }

  /** Gives back the owner's mid-air charges: Skyrunner's when they hold it, else Air Dash's; true when any came back. */
  private static boolean refill(PlayerRef player) {
    Skyrunner skyrunner = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    if (skyrunner != null && skyrunner.isEnabled() && skyrunner.getActiveLevel(player) > 0) {
      return skyrunner.refreshCharge(player);
    }
    AgilityAirDash dash = PairAbility.owned(AgilityAirDash.ID, AgilityAirDash.class);
    if (dash == null || !dash.isEnabled() || dash.getActiveLevel(player) <= 0
        || dash.chargesUsed.getOrDefault(player.uuid(), 0) <= 0) {
      return false;
    }
    dash.refillCharges(player);
    return true;
  }

  /**
   * Blocks from the owner's feet down to the nearest heat block within {@code height}, or -1 when there is none or a
   * solid block that is not hot stands between.
   */
  static int heatDepth(PlayerRef player, int height) {
    BlockRef feet = player.world().blockAt(player.location());
    for (int down = 0; down <= height; down++) {
      BlockRef block = feet.relative(0, -down, 0);
      if (hot(block)) {
        return down;
      }
      if (block.isSolid()) {
        return -1;
      }
    }
    return -1;
  }

  /** Lava, fire, soul fire, magma or a campfire that is lit. */
  static boolean hot(BlockRef block) {
    return NetherFireSources.isSource(block.type()) && !"false".equals(block.state().property("lit"));
  }

  /** In the air on foot: survival or adventure, not flying, gliding, swimming or riding. */
  static boolean airborne(PlayerRef player) {
    GameMode mode = player.gameMode();
    return !player.isOnGround() && (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) && !player.isFlying()
        && !player.isGliding() && !player.isSwimming() && player.vehicle() == null;
  }

  /** Plain and pack: ash and small flames rising from the heat to the feet, and a hoop of air for pack holders. */
  private void rise(PlayerRef player, int depth, FxEmitter fallback) {
    fallback.particle(Particles.WHITE_ASH, 6, 0D, -depth * 0.5D, 0D, 0.3D, 0.04D)
        .particle(Particles.SMALL_FLAME, 2, 0D, -0.4D, 0D, 0.2D, 0.03D)
        .sound(BREEZE_WIND, 0.15F, 1.3F);
    Loc feet = player.location();
    PackScene hoop = PackScene.open(this, feet.add(0D, -0.2D, 0D), 32D, getConfig().checkTicks * 2 + 4, FxKind.AESTHETIC,
        player, 0.4D);
    if (hoop != null) {
      hoop.part(PackLook.GUST_RING, SkillMaterial.AGILITY_AIR, Vec3.ZERO, new Vec3(1.2D, 0.05D, 1.2D), Quat.IDENTITY, 0D);
      hoop.start(3, getConfig().checkTicks * 2);
      hoop.later(getConfig().checkTicks * 2 - 2, () -> hoop.end(5, 1.4D));
    }
  }

  private static final class Rise {
    private final PlayerRef owner;
    private final Loc world;
    private long heated;
    private boolean lifted;
    private volatile TaskHandle task;

    private Rise(PlayerRef owner, Loc world) {
      this.owner = owner;
      this.world = world;
    }

    private void end() {
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
    }
  }

  @ConfigDescription("In the air above lava, fire, magma or a lit campfire your mid-air charges come back and you fall slowly.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How high above a heat block the lift reaches, in blocks, at levels 1, 2 and 3.", impact = "Higher values lift you from farther above the heat.")
    int[] columnHeightByLevel = {8, 12, 16};
    @ConfigDoc(value = "Time over heat between charge refills, in milliseconds, at levels 1, 2 and 3.", impact = "Lower values give charges back faster.")
    long[] refillMillisByLevel = {1000L, 750L, 500L};
    @ConfigDoc(value = "Share of gravity taken away over heat, at levels 1, 2 and 3. Needs the real gravity attribute.", impact = "Higher values glide farther.")
    double[] gravityCutByLevel = {0.4D, 0.5D, 0.6D};
    @ConfigDoc(value = "Ticks between heat checks while you are airborne.", impact = "Lower values react to heat sooner at a small cost.")
    int checkTicks = 5;
  }
}
