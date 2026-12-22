package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityVault;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.adaptation.agility.AgilityWallLatch;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.axe.AxeMotion;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Agility, first ability: with a pickaxe in hand, a natural rock face is a ladder. Hold jump against
 * it to climb, sneak to hang, and vault onto the ledge at the top; from level 2 a short overhang can be crawled. Only
 * the two face blocks in front of the player are read, every two ticks while the climb lasts.
 */
public final class Cragbite extends PairAbility<Cragbite.Config> {
  private static final String SLOT_GRIP = "cragbite-grip";
  private static final Id VAULT_SOUND = Id.minecraft("entity.player.attack.nodamage");
  private static final double HALF_WIDTH = 0.3D;
  private final Map<UUID, Climb> climbs = new ConcurrentHashMap<>();
  private final Map<UUID, PlayerInput> inputs = new ConcurrentHashMap<>();
  private final AgilityWallLatch latch = new AgilityWallLatch(this, new ConcurrentHashMap<>());

  public Cragbite(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("scaffolding"));
    requires(AgilityWallJump.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().climbSpeedByLevel, level) * 20D, 1), 1);
    statLore(v, byLevel(getConfig().blocksPerDurabilityByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInputEvent e) {
    inputs.put(e.player().uuid(), e.input());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    PlayerRef player = e.player();
    Climb climb = climbs.get(player.uuid());
    if (climb != null) {
      climb.jumped = true;
      return;
    }
    if (!inputs.containsKey(player.uuid()) && usable(player) && face(player) != null) {
      fire(player, null, player.location(), false);
      Climb started = climbs.get(player.uuid());
      if (started != null) {
        started.jumped = true;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (climbs.containsKey(player.uuid()) || !usable(player) || face(player) == null) {
      return;
    }
    PlayerInput input = inputs.get(player.uuid());
    if (input != null ? input.jump() || input.sneak() : !player.isOnGround()) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    PlayerRef player = e.player();
    inputs.remove(player.uuid());
    Climb climb = climbs.get(player.uuid());
    if (climb != null) {
      end(player, climb);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Climb climb = new Climb(use.level(), player.location().y());
    if (climbs.putIfAbsent(player.uuid(), climb) != null) {
      return Outcome.MISSED;
    }
    climb.predicted = AxeMotion.grant(player, PickaxesDeclarations.KERNEL_CRAGBITE, new MotionTuning(use.level(), Map.of(
        "active", 1D, "climb", byLevel(getConfig().climbSpeedByLevel, use.level()), "reach", getConfig().reach,
        "maxFall", getConfig().slideSpeed)));
    long period = Math.max(1, getConfig().checkTicks);
    climb.task = AdaptApi.scheduler().repeatEntity(player, () -> step(player, climb), 1L, period,
        () -> climbs.remove(player.uuid(), climb));
    if (climb.task == null) {
      end(player, climb);
      return Outcome.MISSED;
    }
    double breakBoost = byLevel(getConfig().hangingBreakMultiplierByLevel, use.level()) - 1D;
    if (breakBoost > 0D && player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      AdaptAttributeService.get().apply(player, getId().toString(), SLOT_GRIP, Attributes.BLOCK_BREAK_SPEED, breakBoost,
          AttributeOperation.ADD_MULTIPLIED_TOTAL);
    }
    return Outcome.QUIET;
  }

  private void step(PlayerRef player, Climb climb) {
    if (!player.isOnline() || !usable(player)) {
      end(player, climb);
      return;
    }
    BlockRef face = face(player);
    BlockRef ceiling = face == null && climb.level >= 2 ? ceiling(player) : null;
    boolean jump = jumpHeld(player, climb);
    BlockRef front = player.world().blockAt(player.location()).relative(facing(player));
    if (jump && face != null && face.y() == front.y() && face.relative(0, 1, 0).isPassable()
        && face.relative(0, 2, 0).isPassable()) {
      topOut(player, face);
      end(player, climb);
      return;
    }
    if (face == null && ceiling == null) {
      if (jump) {
        topOut(player, front.relative(0, -1, 0));
      }
      end(player, climb);
      return;
    }
    BlockRef grip = face != null ? face : ceiling;
    if (!canInteract(player, grip.location()) || !checkRegion(player, player.location().add(0D, 1D, 0D))) {
      end(player, climb);
      return;
    }
    if (ceiling != null && !crawl(player, climb)) {
      end(player, climb);
      return;
    }
    if (face != null) {
      climb.crawlFrom = null;
    }
    boolean sneaking = player.isSneaking();
    if (!jump && !sneaking && player.isOnGround()) {
      end(player, climb);
      return;
    }
    if (!climb.predicted) {
      latch.hold(player, grip);
      Vec3 velocity = player.velocity();
      double vertical = sneaking ? 0D : jump ? (ceiling != null ? getConfig().ceilingPress
          : byLevel(getConfig().climbSpeedByLevel, climb.level)) : -getConfig().slideSpeed;
      player.setVelocity(new Vec3(velocity.x(), vertical, velocity.z()));
    }
    player.setFallDistance(0F);
    wear(player, climb);
    if (climb.ticks % Math.max(1, getConfig().gripTicks) == 0 && (jump || sneaking)) {
      grip(player, grip, false);
    }
    climb.ticks += Math.max(1, getConfig().checkTicks);
  }

  /** Crawling the overhang: true while the player is still within the configured blocks of where the crawl began. */
  private boolean crawl(PlayerRef player, Climb climb) {
    Loc at = player.location();
    if (climb.crawlFrom == null) {
      climb.crawlFrom = at.position();
    }
    Vec3 moved = at.position().subtract(climb.crawlFrom).withY(0D);
    return moved.length() <= byLevel(getConfig().overhangBlocksByLevel, climb.level);
  }

  /** Pays 1 durability for each full stretch of blocks climbed. */
  private void wear(PlayerRef player, Climb climb) {
    double y = player.location().y();
    climb.climbed += Math.max(0D, y - climb.lastY);
    climb.lastY = y;
    int per = Math.max(1, byLevel(getConfig().blocksPerDurabilityByLevel, climb.level));
    while (climb.climbed >= per) {
      climb.climbed -= per;
      damageHand(player, 1);
    }
  }

  /** At the top of the face: vaults onto the ledge with Vault where it is learned, else with Vault's mantle arc. */
  private void topOut(PlayerRef player, BlockRef ledge) {
    if (!rock(ledge) || !ledge.relative(0, 1, 0).isPassable() || !ledge.relative(0, 2, 0).isPassable()
        || !checkRegion(player, ledge.location().add(0.5D, 1D, 0.5D))) {
      return;
    }
    AgilityVault vault = PairAbility.owned(AgilityVault.ID, AgilityVault.class);
    if (vault == null || !vault.vaultOnto(player, ledge)) {
      Loc top = new Loc(ledge.world(), ledge.x() + 0.5D, ledge.y() + 1D, ledge.z() + 0.5D);
      MotionPush.velocity(player, AgilityVault.mantleVelocity(player, top));
    }
    player.setFallDistance(0F);
    grip(player, ledge, true);
  }

  private void grip(PlayerRef player, BlockRef rock, boolean vault) {
    Loc feet = player.location();
    BlockFace facing = facing(player);
    Vec3 normal = new Vec3(-facing.dx(), 0D, -facing.dz());
    FxArgs args = FxArgs.builder().id("block", rock.type()).vector("normal", normal).flag("vault", vault).build();
    Vec3 face = normal.multiply(-(HALF_WIDTH + 0.05D)).add(0D, vault ? 0.1D : 1.2D, 0D);
    cue(feet, new FxCue(PickaxesDeclarations.CUE_CRAGBITE, args), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          if (vault) {
            fallback.particle(Particles.dust(SkillMaterial.AGILITY_AIR, 0.6F), 4, 0D, 0.05D, 0D, 0.3D, 0D)
                .sound(VAULT_SOUND, 0.5F, 1.1F);
          } else {
            fallback.particle(Particles.blockCrack(rock.state()), 3, face.x(), face.y(), face.z(), 0.1D, 0.02D)
                .sound(Sounds.BLOCK_STONE_HIT, 0.3F, 1.2F);
          }
        });
  }

  private void end(PlayerRef player, Climb climb) {
    climbs.remove(player.uuid(), climb);
    if (climb.task != null) {
      climb.task.cancel();
    }
    latch.release(player);
    AdaptAttributeService.get().remove(player, getId().toString(), SLOT_GRIP, Attributes.BLOCK_BREAK_SPEED);
    AxeMotion.grant(player, PickaxesDeclarations.KERNEL_CRAGBITE, MotionTuning.ofLevel(0));
  }

  private boolean usable(PlayerRef player) {
    return ItemKinds.isPickaxe(player.inventory().mainHand()) && getActiveLevel(player) > 0;
  }

  /** Jump held: the client's keys where the platform sends them, else a climb a jump began and nothing has stopped. */
  private boolean jumpHeld(PlayerRef player, Climb climb) {
    PlayerInput input = inputs.get(player.uuid());
    return input != null ? input.jump() : climb.jumped && !player.isSneaking();
  }

  /** The natural rock face the player presses into at feet or eye height, within reach; null when there is none. */
  @Nullable BlockRef face(PlayerRef player) {
    Loc feet = player.location();
    BlockFace facing = facing(player);
    BlockRef cell = player.world().blockAt(feet);
    double plane = facing.dx() != 0 ? cell.x() + (facing.dx() > 0 ? 1D : 0D) : cell.z() + (facing.dz() > 0 ? 1D : 0D);
    double body = facing.dx() != 0 ? feet.x() : feet.z();
    if (Math.abs(plane - body) - HALF_WIDTH > getConfig().reach) {
      return null;
    }
    BlockRef low = cell.relative(facing);
    if (rock(low)) {
      return low;
    }
    BlockRef high = player.world().blockAt(player.eyeLocation()).relative(facing);
    return rock(high) ? high : null;
  }

  /** The natural rock just above the player's head, for the overhang crawl; null when there is none. */
  private @Nullable BlockRef ceiling(PlayerRef player) {
    BlockRef above = player.world().blockAt(player.eyeLocation()).relative(0, 1, 0);
    return rock(above) ? above : null;
  }

  static boolean rock(BlockRef block) {
    return PickaxeSignals.NATURAL_ROCK.contains(block.type()) && !Mutations.farmed(block);
  }

  static BlockFace facing(PlayerRef player) {
    Vec3 look = player.location().direction();
    if (Math.abs(look.x()) > Math.abs(look.z())) {
      return look.x() > 0D ? BlockFace.EAST : BlockFace.WEST;
    }
    return look.z() > 0D ? BlockFace.SOUTH : BlockFace.NORTH;
  }

  static final class Climb {
    final int level;
    double lastY;
    double climbed;
    int ticks;
    boolean jumped;
    boolean predicted;
    @Nullable Vec3 crawlFrom;
    TaskHandle task;

    Climb(int level, double y) {
      this.level = level;
      this.lastY = y;
    }
  }

  @ConfigDescription("Climb natural rock with a pickaxe in hand as you would a ladder, and vault onto the ledge at the top.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Climb speed in blocks per tick at levels 1, 2 and 3; a ladder is about 0.12.", impact = "Higher values climb faster.")
    double[] climbSpeedByLevel = {0.12D, 0.16D, 0.20D};
    @ConfigDoc(value = "Blocks of overhang ceiling you can crawl along at levels 1, 2 and 3.", impact = "Higher values cross wider overhangs.")
    int[] overhangBlocksByLevel = {0, 3, 3};
    @ConfigDoc(value = "Blocks climbed for each point of pickaxe durability at levels 1, 2 and 3.", impact = "Higher values wear the pickaxe less.")
    int[] blocksPerDurabilityByLevel = {4, 6, 8};
    @ConfigDoc(value = "Break speed multiplier while you hang on the face at levels 1, 2 and 3; 5 cancels the airborne penalty.", impact = "Higher values mine faster on the wall.")
    double[] hangingBreakMultiplierByLevel = {1D, 1D, 5D};
    @ConfigDoc(value = "Blocks between you and the face that still count as touching it.", impact = "Higher values grip from farther away.")
    double reach = 0.4D;
    @ConfigDoc(value = "Downward speed while you hold the face with neither jump nor sneak.", impact = "Higher values slide down faster.")
    double slideSpeed = 0.15D;
    @ConfigDoc(value = "Upward speed that keeps you pressed to an overhang ceiling.", impact = "Higher values hold the ceiling harder.")
    double ceilingPress = 0.02D;
    @ConfigDoc(value = "Ticks between checks of the face.", impact = "Lower values follow the face more closely at a small cost.")
    int checkTicks = 2;
    @ConfigDoc(value = "Ticks between the grit falls of each grip.", impact = "Lower values shed grit more often.")
    int gripTicks = 10;
  }
}
