package art.arcane.adapt.content.adaptation.pickaxe.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBore;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBores;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeDeepCore;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeMiningBoost;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeObsidianRush;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.ToIntBiFunction;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;


/**
 * Tunnel Bore, Deep Core and Obsidian Rush fused: mining stone, deepslate or obsidian bores the 3 by 3 face around it,
 * and deepslate and obsidian mine at the speed of stone, where the version has the break speed attribute. Hands out
 * Prospector's Charges, which open a rough sphere of stone around the wall they are pressed into.
 */
public class Earthshaker extends SkillUpgrade<Earthshaker.Config> {
  private static final double BLAST_RIPPLE = 4D;
  private static final int FUSE_BEAT_TICKS = 10;
  public static final Id ID = Id.adapt("pickaxe/upgrade/earthshaker");

  private static final double STONE_HARDNESS = 1.5D;
  private static final int FACE = 3;

  private static final List<Consumer<Bore>> BORED = new CopyOnWriteArrayList<>();
  private static final List<BiPredicate<PlayerRef, Id>> BOREABLE = new CopyOnWriteArrayList<>();
  private static final List<FaceShaper> SHAPERS = new CopyOnWriteArrayList<>();
  private static final List<BiPredicate<PlayerRef, BlockRef>> CLAIMS = new CopyOnWriteArrayList<>();
  private static volatile @Nullable ToIntBiFunction<PlayerRef, Id> faceDepth;

  private final boolean speedSupported =
      PlatformNeed.usable(List.of(PlatformNeed.attribute(Attributes.BLOCK_BREAK_SPEED)));
  private final PickaxeMiningBoost boost = new PickaxeMiningBoost(this, "stone-speed", Attributes.BLOCK_BREAK_SPEED,
      playerState());
  final ProspectorsCharge charge;

  public Earthshaker() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("crying_obsidian"));
    charge = registerTool(new ProspectorsCharge(this));
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, FACE + "x" + FACE, 1);
    statLore(v, Format.pc(getSpeedShare(level), 0), 2);
    statLore(v, getConfig().durabilityPerBonusBlock, 3);
    statLore(v, getChargeRadius(level), 4);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef origin = e.block();
    if (!bores(player, origin)) {
      return;
    }

    Id originType = origin.type();
    ItemRef tool = player.inventory().mainHand();
    List<BlockRef> targets = plan(player, origin, originType, tool, PickaxeBore.travel(player.location()));
    targets.removeIf(Mutations::farmed);
    if (!targets.isEmpty()) {
      AdaptApi.scheduler().runEntity(player, () -> bore(player, origin, originType, targets), 1);
    }
  }

  /**
   * Earthshaker's sneak 3 by 3 bore from a break of {@code origin} the caller is making, with {@code tool} doing the
   * breaking wherever it sits: the same rules as a pickaxe swing, the face planned now and broken a tick later once the
   * origin is gone, durability and drops off {@code tool}.
   */
  public void quarry(PlayerRef p, BlockRef origin, ItemRef tool, BlockFace face) {
    if (!bores(p, origin, tool)) {
      return;
    }
    Id originType = origin.type();
    List<BlockRef> targets = plan(p, origin, originType, tool, face);
    targets.removeIf(Mutations::farmed);
    if (!targets.isEmpty()) {
      AdaptApi.scheduler().runEntity(p, () -> quarryWith(p, origin, originType, face, tool, targets), 1);
    }
  }

  private void quarryWith(PlayerRef player, BlockRef origin, Id originType, BlockFace face, ItemRef tool,
                          List<BlockRef> targets) {
    if (!player.isOnline() || !player.world().uid().equals(origin.world().uid()) || origin.type().equals(originType)
        || getActiveLevel(player) <= 0) {
      return;
    }
    List<BlockRef> broken = breakWith(player, targets, tool);
    if (broken.isEmpty()) {
      return;
    }
    xpOnBlocks(player, broken, getConfig().xpPerBlock);
    addStat(player, "pickaxe.earthshaker.blocks-bored", broken.size());
    cue(player, MutationCue.WORK);
    Bore done = new Bore(player, origin, face, player.location().direction(), List.copyOf(broken));
    for (Consumer<Bore> listener : BORED) {
      listener.accept(done);
    }
    PickaxeBores.fire(player, done.broken());
  }

  /**
   * Runs one bore of the face at {@code origin} as {@code player} with no swing: {@code origin} and the face around it
   * along {@code face}, shaped as a swing's bore would be, each block passing the region, boreable, farmed and
   * protection rules, broken at once with {@code pickaxe}'s enchantments and durability. Gives no skill XP and does not
   * reach {@link #onBored}, so a listener can call it. Returns the blocks broken.
   */
  public int boreFace(PlayerRef player, BlockRef origin, BlockFace face, ItemRef pickaxe) {
    if (!player.isOnline() || !ItemKinds.isPickaxe(pickaxe) || !player.world().uid().equals(origin.world().uid())) {
      return 0;
    }
    List<BlockRef> targets = new ArrayList<>();
    Loc at = origin.location();
    if ((!AdaptApi.scheduler().isRegionized() || AdaptApi.scheduler().owns(at))
        && boreable(player, origin.type(), pickaxe) && canBlockBreak(player, at)) {
      targets.add(origin);
    }
    targets.addAll(plan(player, origin, origin.type(), pickaxe, face));
    targets.removeIf(Mutations::farmed);
    return breakWith(player, targets, pickaxe).size();
  }

  /** Breaks the targets that still pass the rules with {@code tool}, stopping before it would wear out. */
  private List<BlockRef> breakWith(PlayerRef player, List<BlockRef> targets, ItemRef tool) {
    int cost = getConfig().durabilityPerBonusBlock;
    List<BlockRef> broken = new ArrayList<>(targets.size());
    for (BlockRef target : targets) {
      if (!BonusBreaks.canCharge(tool, cost)) {
        break;
      }
      Loc location = target.location();
      if ((AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(location))
          || !boreable(player, target.type(), tool) || Mutations.farmed(target) || !canBlockBreak(player, location)) {
        continue;
      }
      if (BonusBreaks.breakBlockWith(player, target, tool, cost, BonusBreaks.Drops.WORLD)) {
        broken.add(target);
      }
    }
    return broken;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    Id type = block.type();
    ItemRef tool = player.inventory().mainHand();
    Face shaped = SHAPERS.isEmpty() ? null : shape(player, block);
    boolean hard = PickaxeDeepCore.DEEPSLATE_BLOCKS.contains(type)
        || (PickaxeObsidianRush.isRushTarget(type) && PickaxeObsidianRush.isRushPickaxe(tool))
        || (shaped != null && shaped.hardSpeedAll());
    if (!speedSupported || !hard || !ItemKinds.isPickaxe(tool) || getConfig().boostDurationTicks <= 0) {
      boost.end(player);
      return;
    }

    BlockActionContext context = resolveInteractContext(player, block.location());
    double bonus = context == null ? 0D : stoneSpeedBonus(block.hardness()) * getSpeedShare(context.level());
    if (bonus <= 0D) {
      boost.end(player);
      return;
    }
    if (boost.surge(player, bonus, getConfig().boostDurationTicks)) {
      cue(player, MutationCue.BOON);
      cue(player.eyeLocation(), new FxCue(PickaxesDeclarations.CUE_QUARRY_SURGE, FxArgs.builder()
              .vector("direction", player.location().direction()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback
          .particle(Particles.CRIT, 4, 0, 0.3, 0, 0.2, 0.05)
          .particle(Particles.ELECTRIC_SPARK, 3, 0, 0.3, 0, 0.2, 0.03));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    if (!BonusBreaks.isActive(e.player()) || !charge.discards(e.player(), e.block(), e.brokenState().type())) {
      return;
    }
    for (ItemEntityRef item : e.items()) {
      item.remove();
    }
    e.items().clear();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    ProspectorsCharge.crafted(e);
  }

  /** Pays for the natural blocks a charge opened and reports how its batch ended. */
  void chargeDone(PlayerRef player, List<BlockRef> opened, BuildResult result, boolean putAway) {
    if (!opened.isEmpty()) {
      xpOnBlocks(player, opened, getConfig().xpPerBlock);
      addStat(player, "pickaxe.earthshaker.blocks-blasted", opened.size());
      cue(player, MutationCue.WORK);
    }
    String message = putAway ? TextFormat.RED + Text.key("adapt.tool.pickaxe.prospectors_charge.put_away").resolve() : switch (result.stop()) {
      case TOOL_WORN -> TextFormat.RED + Text.key("adapt.tool.pickaxe.prospectors_charge.worn").resolve();
      case PROTECTED, OUT_OF_REACH -> TextFormat.RED + Text.key("adapt.tool.pickaxe.prospectors_charge.protected").resolve();
      default -> TextFormat.GRAY + Text.key("adapt.tool.pickaxe.prospectors_charge.opened").withMarkup("blocks", String.valueOf(opened.size())).resolve();
    };
    HudStatus.show(player, message);
  }

  void fuseFx(PlayerRef player, BlockRef wall, @Nullable BlockRef charge, int fuseTicks) {
    if (charge != null) {
      burnFuse(player, charge, fuseTicks, 0);
      return;
    }
    FxAttach smoke = Fx.attach(this, player, new FxCue(PickaxesDeclarations.CUE_FUSE_SMOKE, FxArgs.builder()
        .vector("at", wall.center().position()).vector("direction", player.location().direction())
        .integer("ticks", fuseTicks).build()), FxKind.FUNCTIONAL, player);
    if (smoke.active()) {
      AdaptApi.scheduler().runEntity(player, smoke::end, Math.max(1L, fuseTicks));
      return;
    }
    timeline(wall.center(), FxKind.FUNCTIONAL, player)
        .duration(fuseTicks)
        .priority(FxPriority.GAMEPLAY)
        .cullRadius(32)
        .frame((fx, tick, progress) -> {
          fx.particle(Particles.SMOKE, 2, 0, 0.5D, 0, 0.15D, 0.01D);
          if (tick % 10 == 0) {
            fx.sound(Sounds.BLOCK_STONE_BREAK, 0.4F, (float) (0.8D + progress));
          }
        })
        .start();
  }

  /** The pressed charge's fuse burning down: its state steps toward the end and the spark-and-click beat quickens. */
  private void burnFuse(PlayerRef player, BlockRef charge, int fuseTicks, int elapsed) {
    if (elapsed >= fuseTicks || !PickaxesDeclarations.CHARGE.is(charge)) {
      return;
    }
    double progress = (double) elapsed / fuseTicks;
    PickaxesDeclarations.CHARGE.setState(charge, "fuse", Math.min(3, (int) (progress * 4.0D)));
    cue(charge.center(), new FxCue(PickaxesDeclarations.CUE_CHARGE_FUSE, FxArgs.builder()
            .number("pitch", 0.9D + progress).number("rise", 0.3D + (progress * 0.3D)).build()),
        FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player,
        (FxEmitter fallback) -> fallback.particle(Particles.SMOKE, 2, 0, 0.3D, 0, 0.1D, 0.01D));
    int step = Math.max(2, (int) Math.round(FUSE_BEAT_TICKS * (1.0D - (progress * 0.7D))));
    AdaptApi.scheduler().runAt(charge.location(), () -> burnFuse(player, charge, fuseTicks, elapsed + step), step);
  }

  void blastFx(PlayerRef player, BlockRef center) {
    AxeFidelity.shock(center.center(), BLAST_RIPPLE, 1D, player);
    cue(center.center(), new FxCue(PickaxesDeclarations.CUE_BLAST, FxArgs.builder().id("block", center.type())
            .number("radius", BLAST_RIPPLE).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.EXPLOSION, 1, 0, 0, 0, 0, 0)
            .particle(Particles.blockCrack(center.state()), 24, 0, 0, 0, 1.2D, 0.1D)
            .sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.7F, 1.4F));
  }

  /**
   * Whether a charge of {@code player}'s at {@code level} opens a block of {@code type}, with {@code pickaxe} doing the
   * breaking; {@link ProspectorsCharge#addOpenable} adds to the list.
   */
  boolean blastable(PlayerRef player, Id type, int level, ItemRef pickaxe) {
    return ProspectorsCharge.openable(player, type)
        || PickaxeBore.STONE.contains(type)
        || PickaxeDeepCore.DEEPSLATE_BLOCKS.contains(type)
        || PickaxeVein.isOre(type)
        || (level >= getConfig().chargeObsidianLevel && PickaxeObsidianRush.isRushTarget(type)
        && PickaxeObsidianRush.isRushPickaxe(pickaxe));
  }

  private void bore(PlayerRef player, BlockRef origin, Id originType, List<BlockRef> targets) {
    if (!PickaxeBore.ready(this, player, origin, originType)) {
      return;
    }

    ItemRef tool = player.inventory().mainHand();
    Vec3 facing = player.location().direction();
    cue(origin.center(), new FxCue(PickaxesDeclarations.CUE_BORE_START, FxArgs.builder().vector("direction", facing)
            .number("radius", 1.4D).flag("quiet", true).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> TradeLooks.fractureRig(this, origin.center().add(facing.multiply(-0.5D)),
            facing.multiply(-1D), 1.4D, originType, 7, 14, FxKind.AESTHETIC, player));
    List<BlockRef> bored = new ArrayList<>(targets.size());
    Map<BlockRef, Id> before = new LinkedHashMap<>();
    BlockFace face = PickaxeBore.travel(player.location());
    PickaxeBore.breakTargets(this, player, targets, (Id type) -> boreable(player, type, tool),
        getConfig().durabilityPerBonusBlock, (BlockRef target, int index) -> {
          bored.add(target);
          before.put(target, target.type());
          cue(target.center(), new FxCue(PickaxesDeclarations.CUE_BORE_CRUMB, FxArgs.builder().id("block", target.type())
                  .vector("direction", facing).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
              (FxEmitter fallback) -> fallback.particle(Particles.blockCrack(target.state()), 2, 0, 0, 0, 0.2, 0.0));
        }, (int broken) -> {
          if (broken > 0 && player.isOnline()) {
            xpOnBlocks(player, bored, getConfig().xpPerBlock);
            addStat(player, "pickaxe.earthshaker.blocks-bored", broken);
            cue(player, MutationCue.WORK);
          }
          List<BlockRef> gone = changed(before);
          if (!gone.isEmpty()) {
            Bore done = new Bore(player, origin, face, facing, List.copyOf(gone));
            for (Consumer<Bore> listener : BORED) {
              listener.accept(done);
            }
            PickaxeBores.fire(player, done.broken());
          }
        });
  }

  private static List<BlockRef> changed(Map<BlockRef, Id> before) {
    List<BlockRef> gone = new ArrayList<>(before.size());
    for (Map.Entry<BlockRef, Id> entry : before.entrySet()) {
      if (!entry.getKey().type().equals(entry.getValue())) {
        gone.add(entry.getKey());
      }
    }
    return gone;
  }

  /**
   * The cells one bore cuts around {@code origin} along {@code travel}, the origin left out: the fixed 3 by 3 face, or
   * the face a {@link FaceShaper} or {@link #faceDepth} asks for, deeper along the travel direction.
   */
  private List<BlockRef> plan(PlayerRef player, BlockRef origin, Id originType, ItemRef tool, BlockFace travel) {
    Face shaped = SHAPERS.isEmpty() ? null : shape(player, origin);
    ToIntBiFunction<PlayerRef, Id> depthOf = faceDepth;
    int depth = Math.max(shaped == null ? 1 : shaped.depth(), depthOf == null ? 1 : depthOf.applyAsInt(player, originType));
    int width = shaped == null ? FACE : Math.max(1, shaped.width());
    int height = shaped == null ? FACE : Math.max(1, shaped.height());
    BlockFace facing = travel == BlockFace.UP || travel == BlockFace.DOWN ? PickaxeBore.facing(player.location().yaw()) : travel;
    List<BlockRef> targets = new ArrayList<>();
    for (BlockRef cell : cells(travel, facing, origin, width, height, depth)) {
      Loc at = cell.location();
      if ((!AdaptApi.scheduler().isRegionized() || AdaptApi.scheduler().owns(at))
          && boreable(player, cell.type(), tool) && canBlockBreak(player, at)) {
        targets.add(cell);
      }
    }
    return targets;
  }

  /**
   * A {@code width} by {@code height} face {@code depth} deep along {@code travel}, with the origin's layer first and
   * the origin left out; {@code facing} turns the face of an up or down bore. Even sizes run up or toward positive axes
   * from the origin, as Tunnel Bore's 2-high face.
   */
  static List<BlockRef> cells(BlockFace travel, BlockFace facing, BlockRef origin, int width, int height, int depth) {
    List<BlockRef> cells = new ArrayList<>(width * height * depth);
    for (int d = 0; d < depth; d++) {
      for (int h = -((height - 1) / 2); h <= height / 2; h++) {
        for (int w = -((width - 1) / 2); w <= width / 2; w++) {
          if (d == 0 && h == 0 && w == 0) {
            continue;
          }
          if (travel == BlockFace.UP || travel == BlockFace.DOWN) {
            int fx = facing.dx();
            int fz = facing.dz();
            cells.add(origin.relative((h * fx) - (w * fz), d * travel.dy(), (h * fz) + (w * fx)));
          } else {
            boolean widthOnX = travel.dz() != 0;
            cells.add(origin.relative((widthOnX ? w : 0) + (d * travel.dx()), h, (widthOnX ? 0 : w) + (d * travel.dz())));
          }
        }
      }
    }
    return cells;
  }

  private static @Nullable Face shape(PlayerRef player, BlockRef origin) {
    for (FaceShaper shaper : SHAPERS) {
      Face face = shaper.face(player, origin);
      if (face != null) {
        return face;
      }
    }
    return null;
  }

  /** Listens for every finished bore with its face, travel direction and the blocks it really broke. */
  public static Subscription onBored(Consumer<Bore> listener) {
    return add(BORED, listener);
  }

  /** Adds block types a player's bore cuts, beside the stone, deepslate and obsidian list. */
  public static Subscription addBoreable(BiPredicate<PlayerRef, Id> extra) {
    return add(BOREABLE, extra);
  }

  /**
   * Sets how many layers deep a player's bore cuts into a face of a block type, at least 1; the deepest of this and a
   * {@link FaceShaper}'s depth wins. One provider at a time: a later call replaces it, null removes it.
   */
  public static void faceDepth(@Nullable ToIntBiFunction<PlayerRef, Id> depth) {
    faceDepth = depth;
  }

  /** Replaces the 3 by 3 face for one bore; the first shaper with an answer wins. */
  public static Subscription shapeFace(FaceShaper shaper) {
    return add(SHAPERS, shaper);
  }

  /** Lets another ability claim a sneak break: {@link #bores} answers false while a claim holds for it. */
  public static Subscription yieldTo(BiPredicate<PlayerRef, BlockRef> claims) {
    return add(CLAIMS, claims);
  }

  private static <T> Subscription add(List<T> list, T entry) {
    list.add(entry);
    return () -> list.remove(entry);
  }

  /** Earthshaker's stone list: stone and deepslate of every kind; obsidian bores only with a rush pickaxe. */
  public static boolean isStone(Id type) {
    return PickaxeBore.STONE.contains(type) || PickaxeDeepCore.DEEPSLATE_BLOCKS.contains(type);
  }

  /** One finished bore: the swung origin, the face's travel direction and look, and the blocks it really broke. */
  public record Bore(PlayerRef player, BlockRef origin, BlockFace face, Vec3 direction, List<BlockRef> broken) {
  }

  /** Answers the face one bore cuts at {@code origin}, or null to leave it to the next shaper or the 3 by 3 face. */
  @FunctionalInterface
  public interface FaceShaper {
    @Nullable Face face(PlayerRef player, BlockRef origin);
  }

  /**
   * A bore face {@code width} by {@code height}, {@code depth} layers deep; {@code hardSpeedAll} gives every block the
   * stone speed while mining there, not only deepslate and obsidian.
   */
  public record Face(int width, int height, int depth, boolean hardSpeedAll) {
  }

  /**
   * Whether {@code player} breaking {@code origin} sets a bore off: sneaking with the held pickaxe, a block nobody
   * placed and the break rules. The extra blocks of a bore or a vein never bore again, so one swing cannot chain.
   */
  public boolean bores(PlayerRef player, BlockRef origin) {
    return bores(player, origin, player.inventory().mainHand());
  }

  private boolean bores(PlayerRef player, BlockRef origin, ItemRef tool) {
    return player.isSneaking() && !BonusBreaks.isActive(player) && !VEIN_MINED.get(origin) && ItemKinds.isPickaxe(tool)
        && boreable(player, origin.type(), tool) && !Mutations.farmed(origin) && !claimed(player, origin)
        && resolveBlockBreakContext(player, origin.location()) != null;
  }

  private static boolean claimed(PlayerRef player, BlockRef origin) {
    for (BiPredicate<PlayerRef, BlockRef> claim : CLAIMS) {
      if (claim.test(player, origin)) {
        return true;
      }
    }
    return false;
  }

  private static boolean boreable(PlayerRef player, Id type, ItemRef tool) {
    if (boreable(type, tool)) {
      return true;
    }
    for (BiPredicate<PlayerRef, Id> extra : BOREABLE) {
      if (extra.test(player, type)) {
        return true;
      }
    }
    return false;
  }

  /** Earthshaker's own bore list: stone, deepslate, and obsidian with a diamond or netherite pickaxe. */
  public static boolean boreable(Id type, ItemRef tool) {
    return PickaxeBore.STONE.contains(type)
        || PickaxeDeepCore.DEEPSLATE_BLOCKS.contains(type)
        || (PickaxeObsidianRush.isRushTarget(type) && PickaxeObsidianRush.isRushPickaxe(tool));
  }

  static double stoneSpeedBonus(float hardness) {
    return Math.max(0D, (hardness / STONE_HARDNESS) - 1D);
  }

  int getChargeRadius(int level) {
    return Math.max(1, getConfig().chargeRadiusBase + level);
  }

  double getSpeedShare(int level) {
    return Math.min(1D, level * getConfig().speedSharePerLevel);
  }

  @ConfigDescription("Mining stone, deepslate or obsidian bores a 3 by 3 face, the harder blocks mine at stone speed, and Prospector's Charges open stone around them.")
  public static class Config extends SkillUpgrade.ToolConfig {
    @ConfigDoc(value = "Share of the gap to stone speed closed per level on deepslate and obsidian.", impact = "Higher values reach full stone speed at lower levels; capped at the full gap.")
    double speedSharePerLevel = 0.34;
    @ConfigDoc(value = "How long the speed lasts after each swing, in ticks.", impact = "Higher values keep the speed between slow swings.")
    int boostDurationTicks = 60;
    @ConfigDoc(value = "Extra pickaxe durability lost per bored block.", impact = "Higher values wear the pickaxe out faster.")
    int durabilityPerBonusBlock = 1;
    @ConfigDoc(value = "Skill XP for each bored block.", impact = "Higher values reward tunnelling.")
    double xpPerBlock = 0.5;
    @ConfigDoc(value = "Charge radius in blocks before adding the level.", impact = "Higher values open larger spheres at every level.")
    int chargeRadiusBase = 1;
    @ConfigDoc(value = "Ticks between pressing a charge and its blast.", impact = "Higher values give more time to step away.")
    int chargeFuseTicks = 60;
    @ConfigDoc(value = "Blocks a blast breaks per tick.", impact = "Higher values open the sphere faster but cost more block updates per tick.")
    int chargeBlocksPerTick = 12;
    @ConfigDoc(value = "How long ores just outside the sphere glow, in ticks.", impact = "Higher values keep the outlines up longer.")
    int chargeGlowTicks = 200;
    @ConfigDoc(value = "Level from which a charge also opens obsidian, with a diamond or netherite pickaxe.", impact = "Lower values let charges open obsidian sooner.")
    int chargeObsidianLevel = 3;
  }
}
