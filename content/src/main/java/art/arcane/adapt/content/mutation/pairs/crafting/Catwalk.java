package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Crafting leading Agility, second ability: an Air Dash over a drop, in boots you made, unrolls a one-block walkway
 * under you and on ahead while you keep sprinting, climbing or falling with your look. Each block is paid in boot
 * durability and crumbles a few seconds after you leave it.
 */
public final class Catwalk extends PairAbility<Catwalk.Config> {
  private static final Id WALKWAY = Id.minecraft("oak_planks");
  /** Enough to pass a dash's fastest tick, about 1.4 blocks, and still gain on it. */
  private static final int BLOCKS_PER_TICK = 3;
  /** Half a block plus half a player's width. */
  private static final double BODY_CLEARANCE = 0.8D;
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "crafting-catwalk");
  private final Map<UUID, Walk> walks = playerState();
  private final Map<UUID, Long> readyAt = playerState();
  private Subscription skyDash = Subscription.NONE;
  private Subscription airDash = Subscription.NONE;

  public Catwalk(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_planks"));
    requires(AgilityAirDash.ID);
    AgilityAirDash.excludeLanding(getId(), terrain::owns);
  }

  /** Whether {@code block} is a live walkway block of the Catwalk of {@code pair}; it never counts as a landing. */
  static boolean walkway(SkillPair pair, BlockRef block) {
    Catwalk catwalk = PairAbility.owned(Signature.id(new MutationSlot(pair, AbilitySlot.SECOND)), Catwalk.class);
    return catwalk != null && catwalk.terrain.owns(block);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
    skyDash = Skyrunner.onDash(this::dashed);
    airDash = AgilityAirDash.onDashed(getId(), (PlayerRef player, MotionResult result) -> dashed(player));
  }

  @Override
  public void unregister() {
    skyDash.cancel();
    airDash.cancel();
    for (Walk walk : walks.values()) {
      walk.task.cancel();
    }
    walks.clear();
    terrain.stop();
    super.unregister();
  }

  /** The engine cooldown stays off: the walkway's own cooldown starts when it ends. */
  @Override
  public long cooldownMillis(int level) {
    return 0L;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxBlocksByLevel, level), 1);
    statLore(v, Format.duration(super.cooldownMillis(level), 0), 2);
  }

  private void dashed(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || walks.containsKey(player.uuid())
        || AdaptApi.clock().millis() < readyAt.getOrDefault(player.uuid(), 0L)
        || !Forging.craftedBy(player.inventory().armor(EquipmentSlot.FEET), player) || !overDrop(player)) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  /** The ground under the player is more than the configured drop below their feet, or is lava or water. */
  private boolean overDrop(PlayerRef player) {
    Loc feet = player.location();
    double drop = getConfig().minDrop + getConfig().jumpClearance;
    BlockRef below = player.world().blockAt(feet.blockX(), feet.blockY(), feet.blockZ());
    for (int step = 0; step <= Math.ceil(drop) + 1; step++) {
      BlockRef cell = below.relative(BlockFace.DOWN, step);
      if (cell.isLiquid()) {
        return true;
      }
      if (cell.isSolid()) {
        return feet.y() - (cell.y() + 1D) > drop;
      }
    }
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc feet = player.location();
    Walk walk = new Walk(player.uuid(), feet.world(), use.level(), feet.blockX(), feet.blockY() - 1, feet.blockZ());
    walk.heading = levelLook(player, walk.heading);
    if (!lay(player, walk)) {
      return Outcome.MISSED;
    }
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    walk.airCharges = sky == null ? 0 : sky.charges.getOrDefault(player.uuid(), 0);
    walks.put(player.uuid(), walk);
    walk.task = AdaptApi.scheduler().repeatEntity(player, () -> tick(player, walk), 1L, 1L, () -> walks.remove(walk.player, walk));
    return Outcome.QUIET;
  }

  private void tick(PlayerRef player, Walk walk) {
    if (!walk.ended && (!player.isValid() || player.isDead() || !player.world().uid().equals(walk.world.uid()))) {
      end(walk, player);
    }
    if (!walk.ended) {
      Loc feet = player.location();
      BlockRef floor = walk.world.blockAt(feet.blockX(), (int) Math.floor(feet.y() - 0.01D), feet.blockZ());
      for (Step step : walk.steps) {
        if (step.block.x() == floor.x() && step.block.y() == floor.y() && step.block.z() == floor.z()) {
          step.lease.extend(1);
        }
      }
      int cap = byLevel(getConfig().maxBlocksByLevel, walk.level);
      if (!player.isSprinting() || walk.laid >= cap
          || (player.isOnGround() && floor.isSolid() && !terrain.owns(floor))) {
        end(walk, player);
      }
      for (int block = 0; block < BLOCKS_PER_TICK && !walk.ended && walk.laid < cap
          && ahead(player, walk) < getConfig().leadBlocks; block++) {
        advance(player, walk);
        if (!lay(player, walk)) {
          end(walk, player);
        }
      }
    }
    holdAirCharges(player, walk);
    crumble(walk);
    if (walk.ended && walk.steps.isEmpty()) {
      walk.task.cancel();
      walks.remove(walk.player, walk);
    }
  }

  /** Horizontal blocks from the player to the newest walkway block along its heading; negative when it is behind them. */
  private static double ahead(PlayerRef player, Walk walk) {
    if (walk.steps.isEmpty()) {
      return 0D;
    }
    Loc feet = player.location();
    double dx = walk.x + 0.5D - feet.x();
    double dz = walk.z + 0.5D - feet.z();
    return dx * walk.heading.x() + dz * walk.heading.z();
  }

  /** Whether the walkway's head is in front of the player and outside their body. */
  private static boolean clear(PlayerRef player, Walk walk) {
    Loc feet = player.location();
    double dx = Math.abs(walk.x + 0.5D - feet.x());
    double dz = Math.abs(walk.z + 0.5D - feet.z());
    return ahead(player, walk) > 0D && Math.max(dx, dz) >= BODY_CLEARANCE;
  }

  /** The player's look without its tilt, or {@code fallback} when they look straight up or down. */
  private static Vec3 levelLook(PlayerRef player, Vec3 fallback) {
    Vec3 look = player.location().direction().withY(0D);
    return look.lengthSquared() <= 1.0E-6D ? fallback : look.normalize();
  }

  /** Lays the block at the walk's head, paid in boot durability; false when the walkway has to end there. */
  private boolean lay(PlayerRef player, Walk walk) {
    BlockRef cell = walk.world.blockAt(walk.x, walk.y, walk.z);
    ItemRef boots = player.inventory().armor(EquipmentSlot.FEET);
    if (cell.isLiquid() || !(cell.isAir() || cell.isReplaceable()) || !Forging.craftedBy(boots, player)) {
      return false;
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(WALKWAY);
    TemporaryTerrain.Lease lease = terrain.place(player, List.of(new TemporaryTerrain.BlockChange(cell, state)),
        (int) (getConfig().lingerMillis / 50L), new TemporaryTerrain.Rules(true, true, 0, true, true, null));
    if (lease == null) {
      return false;
    }
    if (!Forging.wear(player, List.of(boots), getConfig().wearPerBlock)) {
      lease.release();
      return false;
    }
    walk.steps.add(new Step(cell, lease));
    walk.laid++;
    cue(cell.center(), new FxCue(CraftingPairCues.CATWALK, FxArgs.builder().id("block", WALKWAY).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.dust(SkillMaterial.AGILITY_LEATHER, 0.8F), 3, 0D, 0.55D, 0D, 0.2D, 0.01D)
            .sound(Sounds.BLOCK_WOOD_PLACE, 0.5F, 1.6F));
    return true;
  }

  /**
   * Moves the head one block along the player's level look, one axis at a time so each block shares a face with the
   * last, and one block up or down per two forward at the steepest look.
   */
  private void advance(PlayerRef player, Walk walk) {
    Vec3 flat = levelLook(player, walk.heading);
    walk.heading = flat;
    walk.errorX += Math.abs(flat.x());
    walk.errorZ += Math.abs(flat.z());
    if (walk.errorX >= walk.errorZ) {
      walk.x += flat.x() >= 0D ? 1 : -1;
      walk.errorX -= 1D;
    } else {
      walk.z += flat.z() >= 0D ? 1 : -1;
      walk.errorZ -= 1D;
    }
    double tilt = Math.max(-1D, Math.min(1D, -player.location().pitch() / getConfig().maxPitchDegrees));
    // A plank rising into the player's own body is refused, which would end the walkway.
    if (tilt <= 0D || clear(player, walk)) {
      walk.errorY += tilt * getConfig().risePerBlock;
    }
    if (walk.errorY >= 1D) {
      walk.y++;
      walk.errorY -= 1D;
    } else if (walk.errorY <= -1D) {
      walk.y--;
      walk.errorY += 1D;
    }
  }

  /**
   * Skyrunner refills its mid-air charges on any ground and has no landing filter, so a take-off from a walkway block
   * is set back to the charges the runner held in the air before it.
   */
  private void holdAirCharges(PlayerRef player, Walk walk) {
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    if (sky == null || !player.isValid()) {
      return;
    }
    if (player.isOnGround()) {
      Loc feet = player.location();
      walk.onWalkway = terrain.owns(walk.world.blockAt(feet.blockX(), (int) Math.floor(feet.y() - 0.01D), feet.blockZ()));
      return;
    }
    int held = sky.charges.getOrDefault(player.uuid(), 0);
    if (walk.onWalkway && held > walk.airCharges) {
      sky.setCharges(player, walk.airCharges, sky.getMidAirCharges(sky.getActiveLevel(player)));
      held = walk.airCharges;
    }
    walk.onWalkway = false;
    walk.airCharges = held;
  }

  private void end(Walk walk, PlayerRef player) {
    if (walk.ended) {
      return;
    }
    walk.ended = true;
    long cooldown = super.cooldownMillis(walk.level);
    readyAt.put(walk.player, AdaptApi.clock().millis() + cooldown);
    if (player.isValid()) {
      HudStatus.cooldown(player, this, cooldown);
    }
  }

  /** Plays the crumble where a walkway block's lease ran out, and forgets it. */
  private void crumble(Walk walk) {
    List<Step> gone = new ArrayList<>();
    for (Step step : walk.steps) {
      if (!step.lease.live()) {
        gone.add(step);
      }
    }
    for (Step step : gone) {
      walk.steps.remove(step);
      Loc at = step.block.center();
      cue(at, new FxCue(CraftingPairCues.CATWALK, FxArgs.builder().id("block", WALKWAY).flag("crumble", true).build()),
          FxPriority.AMBIENT, FxKind.AESTHETIC, null, (FxEmitter fx) -> fx
              .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(WALKWAY)), 8, 0D, 0D, 0D, 0.3D, 0.05D)
              .sound(Sounds.BLOCK_WOOD_BREAK, 0.35F, 1.3F));
      GuardFx.packDrop(this, at, null, PackLook.FRAGMENT, SkillMaterial.CRAFTING_WARM_IRON, 3, 0.2D, walk.heading, 0.8D, 8);
    }
  }

  /** One walkway block and the lease that holds it. */
  private record Step(BlockRef block, TemporaryTerrain.Lease lease) {
  }

  /** A walkway being laid: the newest block's cell and the stepping state that picks the next. */
  private static final class Walk {
    private final UUID player;
    private final WorldRef world;
    private final int level;
    private final List<Step> steps = new ArrayList<>();
    private int laid;
    private int x;
    private int y;
    private int z;
    private double errorX;
    private double errorZ;
    private double errorY;
    private Vec3 heading = new Vec3(0D, 0D, 1D);
    private boolean ended;
    private boolean onWalkway;
    private int airCharges;
    private TaskHandle task;

    private Walk(UUID player, WorldRef world, int level, int x, int y, int z) {
      this.player = player;
      this.world = world;
      this.level = level;
      this.x = x;
      this.y = y;
      this.z = z;
    }
  }

  @ConfigDescription("An Air Dash over a drop in boots you made lays a walkway along the dash and on ahead while you sprint.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most walkway blocks per dash at levels 1, 2 and 3.", impact = "Higher values cross wider gaps.")
    int[] maxBlocksByLevel = {12, 20, 28};
    @ConfigDoc(value = "Blocks the ground must lie below your feet, after a sprint jump's height, for a dash to start a walkway.", impact = "Higher values need a deeper drop.")
    double minDrop = 3D;
    @ConfigDoc(value = "Height a sprint jump lifts the feet, taken off the measured drop.", impact = "Higher values ignore more of the jump's own height.")
    double jumpClearance = 1.25D;
    @ConfigDoc(value = "Steepest look up or down, in degrees, the walkway follows.", impact = "Lower values reach the steepest slope with a smaller tilt of the head.")
    double maxPitchDegrees = 30D;
    @ConfigDoc(value = "Blocks of rise or fall per block forward at the steepest look.", impact = "Higher values climb and drop faster.")
    double risePerBlock = 0.5D;
    @ConfigDoc(value = "Blocks the walkway keeps laid ahead of you.", impact = "Higher values lay further in front.")
    double leadBlocks = 2.5D;
    @ConfigDoc(value = "Milliseconds a walkway block stays after you leave it.", impact = "Higher values let a follower use the walkway longer.")
    long lingerMillis = 6_000L;
    @ConfigDoc(value = "Boot durability per walkway block, taken from the Masterwork bonus first.", impact = "Higher values wear your boots faster.")
    int wearPerBlock = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
