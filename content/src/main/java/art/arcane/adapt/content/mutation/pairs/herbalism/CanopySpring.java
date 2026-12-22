package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityHighJump;
import art.arcane.adapt.content.adaptation.agility.AgilitySuperJump;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Herbalism leading Agility, third ability: natural leaves, sugar cane and bamboo work as Skyrunner walls and refill
 * mid-air charges, and leaves, hay and ripe crops catch any fall, keep the run bonus, spare the crop and spring the
 * next jump as a Super Jump.
 */
public final class CanopySpring extends PairAbility<CanopySpring.Config> {
  static final String CUE = "canopy_spring";
  static final int PHASE_LATCH = 0;
  static final int PHASE_LAND = 1;
  static final int PHASE_SPRING = 2;
  static final String STAT_REFRESHES = "herbalism.canopy-spring.refreshes";
  static final String STAT_CATCHES = "herbalism.canopy-spring.catches";
  static final String STAT_SPRINGS = "herbalism.canopy-spring.springs";
  private static final Id REFRESHES = Id.adapt("herbalism/canopy_spring");
  private static final Id HAY_REFRESHES = Id.adapt("herbalism/canopy_spring_hay");
  private static final Id HAY = Id.minecraft("hay_block");
  private static final Id SUGAR_CANE = Id.minecraft("sugar_cane");
  private static final Id BAMBOO = Id.minecraft("bamboo");
  private static final Id FARMLAND = Id.minecraft("farmland");
  private static final Id LATCH_SOUND = Id.minecraft("block.azalea_leaves.step");
  private static final Id LAND_SOUND = Id.minecraft("block.hay_block.fall");
  private static final Id SPRING_SOUND = Id.minecraft("block.grass.step");
  private final Map<UUID, BlockPos> touching = playerState();
  private final Map<UUID, Boolean> airborne = playerState();
  private final Map<UUID, Window> windows = playerState();
  private final List<Subscription> hooks = new ArrayList<>();

  public CanopySpring(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_leaves"));
    requires(Skyrunner.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().refreshPerTouchByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().jumpScaleByLevel, level), 1) + "x", 2);
    statLore(v, byLevel(getConfig().airtimeCapByLevel, level), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    hooks.add(Skyrunner.latchSource((PlayerRef player, BlockRef block) -> holds(player) && latchSurface(block)));
    hooks.add(AgilitySuperJump.heightScale((PlayerRef player) -> {
      Window window = open(player);
      return window == null ? 1D : byLevel(getConfig().jumpScaleByLevel, getActiveLevel(player));
    }));
    hooks.add(AgilitySuperJump.onJump((PlayerRef player) -> {
      if (open(player) != null) {
        fire(player, null, player.location(), false, Boolean.TRUE);
      }
    }));
  }

  @Override
  public void unregister() {
    for (Subscription hook : hooks) {
      hook.cancel();
    }
    hooks.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    if (player.isOnGround()) {
      touching.remove(player.uuid());
      if (airborne.remove(player.uuid()) != null) {
        BlockRef landing = landing(player);
        if (landing != null) {
          fire(player, null, player.location(), false, new Landing(landing));
        }
      }
      return;
    }
    if (!holds(player) || player.isInWater()) {
      airborne.remove(player.uuid());
      touching.remove(player.uuid());
      return;
    }
    airborne.put(player.uuid(), true);
    BlockRef side = side(player);
    if (side == null) {
      touching.remove(player.uuid());
    } else if (!side.pos().equals(touching.put(player.uuid(), side.pos()))) {
      fire(player, null, side.center(), false, side);
    }
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (e.cause() == DamageCause.FALL && e.entity() instanceof PlayerRef player && holds(player)
        && requirementsMet(player) && landing(player) != null) {
      e.setCancelled(true);
    }
  }

  /** A holder landing in a ripe crop does not trample the farmland under it. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    BlockRef soil = e.clickedBlock();
    if (e.action() == InteractAction.PHYSICAL && soil != null && FARMLAND.equals(soil.type()) && holds(e.player())
        && ripe(soil.relative(0, 1, 0))) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    PlayerRef player = e.player();
    if (open(player) != null && !AgilitySuperJump.charging(player)) {
      fire(player, null, player.location(), false, Boolean.FALSE);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BlockRef touched = context(BlockRef.class);
    if (touched != null) {
      return touch(player, touched, use.level());
    }
    Landing landing = context(Landing.class);
    if (landing != null) {
      return land(player, landing.block(), use.level());
    }
    Boolean superJump = context(Boolean.class);
    Window window = windows.remove(player.uuid());
    if (superJump == null || window == null) {
      return Outcome.MISSED;
    }
    if (!superJump) {
      AgilityHighJump.airJump(player, getConfig().springHeight * byLevel(getConfig().jumpScaleByLevel, use.level()));
    }
    addStat(player, STAT_SPRINGS, 1);
    show(player, player.location(), PHASE_SPRING, window.state());
    return Outcome.QUIET;
  }

  /** A latch on living plants or hay refills mid-air charges up to the airtime's cap. */
  private Outcome touch(PlayerRef player, BlockRef block, int level) {
    boolean hay = HAY.equals(block.type());
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    if (sky == null || (hay && AgilityMoves.Airtime.count(player, HAY_REFRESHES) >= getConfig().hayRefreshesPerAirtime)) {
      return Outcome.MISSED;
    }
    int per = hay ? 1 : byLevel(getConfig().refreshPerTouchByLevel, level);
    int cap = byLevel(getConfig().airtimeCapByLevel, level);
    int given = 0;
    while (given < per && AgilityMoves.Airtime.count(player, REFRESHES) < cap && sky.refundCharge(player)) {
      AgilityMoves.Airtime.take(player, REFRESHES, cap);
      given++;
    }
    if (given <= 0) {
      return Outcome.MISSED;
    }
    if (hay) {
      AgilityMoves.Airtime.take(player, HAY_REFRESHES, getConfig().hayRefreshesPerAirtime);
    }
    addStat(player, STAT_REFRESHES, given);
    show(player, block.center(), PHASE_LATCH, block.state());
    return Outcome.QUIET;
  }

  /** A caught landing: the run bonus is held and the next jump within the window springs. */
  private Outcome land(PlayerRef player, BlockRef block, int level) {
    Slipstream stream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    if (stream != null) {
      stream.holdRun(player.uuid(), AdaptApi.clock().millis() + getConfig().runHoldMillis);
    }
    windows.put(player.uuid(), new Window(AdaptApi.clock().tick() + getConfig().jumpWindowTicks, block.state()));
    player.setFallDistance(0F);
    addStat(player, STAT_CATCHES, 1);
    show(player, player.location(), PHASE_LAND, block.state());
    return Outcome.QUIET;
  }

  private void show(PlayerRef player, Loc at, int phase, BlockStateRef state) {
    FxArgs args = FxArgs.builder().integer("phase", phase).id("block", state.type()).build();
    Id sound = phase == PHASE_LATCH ? LATCH_SOUND : phase == PHASE_LAND ? LAND_SOUND : SPRING_SOUND;
    double rise = phase == PHASE_SPRING ? 0.15D : 0.02D;
    HerbalismFidelity.cue(this, at, CUE, args, FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(state), getConfig().fallbackCrumbs, 0D, 0.1D, 0D, 0.3D, rise)
            .sound(sound, 0.5F, phase == PHASE_SPRING ? 1.3F : 1.0F));
  }

  /** The open spring window, or null; a lapsed one is dropped. */
  private @Nullable Window open(PlayerRef player) {
    Window window = windows.get(player.uuid());
    if (window != null && AdaptApi.clock().tick() > window.untilTick()) {
      windows.remove(player.uuid(), window);
      return null;
    }
    return window;
  }

  /** A holder of this ability on foot or in the air, not gliding or riding. */
  boolean holds(PlayerRef player) {
    return getActiveLevel(player) > 0 && !player.isGliding() && player.vehicle() == null;
  }

  /** Natural leaves, sugar cane and bamboo: the plants the wall latch takes. */
  static boolean latchSurface(BlockRef block) {
    Id type = block.type();
    if (ItemKinds.isLeaves(type)) {
      return !"true".equals(block.state().property("persistent"));
    }
    return SUGAR_CANE.equals(type) || BAMBOO.equals(type);
  }

  private static boolean ripe(BlockRef block) {
    return !block.isAir() && HerbalismHarvest.isMature(block);
  }

  /** The plant or hay block in reach on the side the player faces, at the feet or the body; null when none. */
  @Nullable BlockRef side(PlayerRef player) {
    Loc at = player.location();
    double yaw = Math.toRadians(at.yaw());
    double lookX = -Math.sin(yaw);
    double lookZ = Math.cos(yaw);
    int dx = Math.abs(lookX) >= Math.abs(lookZ) ? (int) Math.signum(lookX) : 0;
    int dz = dx == 0 ? (int) Math.signum(lookZ) : 0;
    int x = (int) Math.floor(at.x() + dx * getConfig().reach);
    int z = (int) Math.floor(at.z() + dz * getConfig().reach);
    for (int up = 0; up <= 1; up++) {
      BlockRef block = at.world().blockAt(x, at.blockY() + up, z);
      if (latchSurface(block) || HAY.equals(block.type())) {
        return block;
      }
    }
    return null;
  }

  /** The leaves, hay or ripe crop the player stands on or in; null when the ground catches nothing. */
  @Nullable BlockRef landing(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    if (ripe(feet)) {
      return feet;
    }
    if (FARMLAND.equals(feet.type()) && ripe(feet.relative(0, 1, 0))) {
      return feet.relative(0, 1, 0);
    }
    BlockRef below = feet.relative(0, -1, 0);
    if (ItemKinds.isLeaves(below.type()) || HAY.equals(below.type()) || ripe(below)) {
      return below;
    }
    return null;
  }

  private void forget(UUID player) {
    touching.remove(player);
    airborne.remove(player);
    windows.remove(player);
  }

  private record Landing(BlockRef block) {
  }

  /** The spring a caught landing opened: the last tick a jump still counts and the block that caught you. */
  private record Window(long untilTick, BlockStateRef state) {
  }

  @ConfigDescription("Leaves, cane and bamboo refill air charges, and leaves, hay and ripe crops catch your fall and spring your next jump.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Mid-air charges a latch on leaves, cane or bamboo refills at levels 1, 2 and 3.", impact = "Higher values keep you in the canopy longer.")
    int[] refreshPerTouchByLevel = {1, 1, 2};
    @ConfigDoc(value = "Most charges plants refill in one airtime at levels 1, 2 and 3.", impact = "Higher values allow longer chains through the trees.")
    int[] airtimeCapByLevel = {3, 4, 6};
    @ConfigDoc(value = "Charges hay refills in one airtime.", impact = "Higher values make hay bales a better wall.")
    int hayRefreshesPerAirtime = 1;
    @ConfigDoc(value = "Height of the sprung jump at levels 1, 2 and 3, as a multiple of the spring height and of a Super Jump's height.", impact = "Higher values spring higher.")
    double[] jumpScaleByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Height of a plain jump sprung at a scale of 1, in blocks; a Super Jump's own height.", impact = "Higher values spring higher.")
    double springHeight = 2D;
    @ConfigDoc(value = "Ticks after a caught landing in which a jump springs.", impact = "Higher values give you longer to jump.")
    int jumpWindowTicks = 12;
    @ConfigDoc(value = "How long a caught landing keeps the Slipstream run bonus, in milliseconds.", impact = "Higher values keep your speed through longer pauses.")
    long runHoldMillis = 1_500L;
    @ConfigDoc(value = "Blocks from the body's centre a side plant can be and still count as touched.", impact = "Higher values latch from farther away.")
    double reach = 0.6D;
    @ConfigDoc(value = "Crumbs of the block shown to players without the client mod.", impact = "Higher values show more debris.")
    int fallbackCrumbs = 5;
  }
}
