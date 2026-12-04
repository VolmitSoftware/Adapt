package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AgilityDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Agility leading Seaborne, second ability: you can latch onto falling water and bubble columns as if they were walls,
 * and those latches do not use up Skyrunner's charges.
 */
public final class WaterfallLatch extends PairAbility<WaterfallLatch.Config> {
  private static final Id CUE_LATCH = Id.adapt("agility/waterfall_latch");
  private static final Id WATER = Id.minecraft("water");
  private static final Id BUBBLE_COLUMN = Id.minecraft("bubble_column");
  private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
  private final Map<UUID, Integer> used = playerState();
  private final Map<UUID, Boolean> hanging = playerState();
  private final Map<UUID, Integer> chargesBefore = playerState();
  private Subscription latchKey = Subscription.NONE;

  public WaterfallLatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("water_bucket"));
    requires(Skyrunner.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().latchesByLevel, level)), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    latchKey = BindingRoute.hold(this, AgilityDeclarations.WALL_JUMP, (PlayerRef player) -> latch(player, true),
        (PlayerRef player) -> latch(player, false));
  }

  @Override
  public void unregister() {
    latchKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    if (e.isSneaking() && getActiveLevel(e.player()) > 0 
        && BindingRoute.vanilla(e.player(), AgilityDeclarations.WALL_JUMP)) {
      chargesBefore.put(e.player().uuid(), AgilityMoves.airCharges(e.player()));
    }
  }

  /** Runs after Skyrunner's HIGHEST handler and gives back the charge its high jump took. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (BindingRoute.vanilla(e.player(), AgilityDeclarations.WALL_JUMP)) {
      latch(e.player(), e.isSneaking());
    }
  }

  private void latch(PlayerRef player, boolean down) {
    if (!down) {
      if (hanging.remove(player.uuid()) != null) {
        MotionPush.velocity(player, player.velocity().withY(getConfig().jumpVelocity));
        player.setFallDistance(0F);
      }
      return;
    }
    Integer before = chargesBefore.remove(player.uuid());
    if (before == null) {
      before = AgilityMoves.airCharges(player);
    }
    int level = getActiveLevel(player);
    Skyrunner sky = AgilityMoves.skyrunner();
    if (player.isOnGround() || level <= 0 || AgilityMoves.level(sky, player) <= 0 || sky.latch.findWall(player) != null
        || used.getOrDefault(player.uuid(), 0) >= byLevel(getConfig().latchesByLevel, level) || !besideWater(player)) {
      return;
    }
    fire(player, null, player.location(), false, new Charges(before));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!used.isEmpty() && e.player().isOnGround()) {
      used.remove(e.player().uuid());
      hanging.remove(e.player().uuid());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Charges charges = context(Charges.class);
    int spent = charges == null ? 0 : charges.before() - AgilityMoves.airCharges(player);
    if (spent > 0) {
      AgilityMoves.refundAirCharges(player, spent);
    }
    used.merge(player.uuid(), 1, Integer::sum);
    Vec3 normal = waterNormal(player);
    if (MotionGrant.live() && normal != null
        && MotionLedger.port().enter(player, AgilityMotionIds.KERNEL_SKYRUNNER, AgilityKernels.LATCHED, normal)) {
      cue(player.location(), new FxCue(CUE_LATCH, AgilityMoves.args(this).vector("normal", normal).build()), FxPriority.GAMEPLAY,
          FxKind.AESTHETIC, player, (FxEmitter fx) -> { });
      return Outcome.INSTANT;
    }
    hanging.put(player.uuid(), true);
    hang(player, getConfig().holdTicks);
    cue(player.location(), AgilityMoves.cue(CUE_LATCH, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.SPLASH, 8, 0.3D)
        .sound(Sounds.ENTITY_DOLPHIN_SPLASH, 0.6F, 1.2F));
    return Outcome.INSTANT;
  }

  private void hang(PlayerRef player, int ticksLeft) {
    if (!player.isOnline() || !hanging.containsKey(player.uuid()) || ticksLeft <= 0) {
      hanging.remove(player.uuid());
      return;
    }
    if (!AgilityMoves.latchHeld(player)) {
      return;
    }
    MotionPush.velocity(player, Vec3.ZERO);
    player.setFallDistance(0F);
    AdaptApi.scheduler().runEntity(player, () -> hang(player, ticksLeft - 1), 1L);
  }

  /** The face normal pointing away from the water beside the player, or null. */
  private static @Nullable Vec3 waterNormal(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    for (int[] side : SIDES) {
      for (int dy = 0; dy <= 1; dy++) {
        Id type = feet.relative(side[0], dy, side[1]).type();
        if (WATER.equals(type) || BUBBLE_COLUMN.equals(type)) {
          return new Vec3(-side[0], 0D, -side[1]);
        }
      }
    }
    return null;
  }

  private static boolean besideWater(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    for (int[] side : SIDES) {
      for (int dy = 0; dy <= 1; dy++) {
        Id type = feet.relative(side[0], dy, side[1]).type();
        if (WATER.equals(type) || BUBBLE_COLUMN.equals(type)) {
          return true;
        }
      }
    }
    return false;
  }

  /** Skyrunner's charges before the sneak. */
  private record Charges(int before) {
  }

  @ConfigDescription("Falling water and bubble columns hold you like walls, without spending Skyrunner charges.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Water latches per airtime at levels 1, 2 and 3.", impact = "Higher values chain more water latches.")
    int[] latchesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks you can hang on one water latch.", impact = "Higher values let you hang longer.")
    int holdTicks = 40;
    @ConfigDoc(value = "Upward speed of the jump off the water, in blocks per tick.", impact = "Higher values jump higher.")
    double jumpVelocity = 0.75D;
  }
}
