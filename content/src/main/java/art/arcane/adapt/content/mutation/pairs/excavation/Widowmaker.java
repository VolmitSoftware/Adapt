package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Excavation leading Axes, second ability: a sneak right-click on the lowest log of a natural tree with an axe grubs
 * out its roots and drops the whole tree the way the player faces. It leans and creaks, swings down as one rigid
 * column, and everything on its line takes damage for each log, is knocked flat and takes Sunder stacks. The logs and
 * leaves come to the player as Timberfall delivers them.
 */
public final class Widowmaker extends PairAbility<Widowmaker.Config> {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id BIG_FALL = Id.minecraft("entity.generic.big_fall");
  private static final Set<Id> ROOTS = Set.of(Id.minecraft("rooted_dirt"), Id.minecraft("mangrove_roots"),
      Id.minecraft("muddy_mangrove_roots"));
  private static final Set<Id> COVER = Set.of(Id.minecraft("snow"), Id.minecraft("snow_block"),
      Id.minecraft("powder_snow"), Id.minecraft("moss_carpet"));
  private static final int MAX_PARTS = 48;
  private static final int FALL_STEPS = 3;
  private static final int LAND_CUE_TICKS = 12;

  public Widowmaker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().perLogDamageByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().maxDamageByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    BlockRef base = e.clickedBlock();
    PlayerRef player = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || (e.hand() != null && e.hand() != Hand.MAIN_HAND)
        || base == null || !player.isSneaking() || !ItemKinds.isAxe(player.inventory().mainHand())
        || getActiveLevel(player) <= 0 || !AxeFelling.isWood(base.type())
        || AxeFelling.isWood(base.relative(0, -1, 0).type()) || !onNaturalGround(player)) {
      return;
    }
    if (fire(player, null, base.location(), Mutations.farmed(base), base)) {
      e.setCancelled(true);
    }
  }

  private static boolean onNaturalGround(PlayerRef player) {
    Loc at = player.location();
    BlockRef ground = at.world().blockAt(at.blockX(), (int) Math.floor(at.y() - 0.01D), at.blockZ());
    return ground.isSolid() && !XpProvenance.isPlayerPlaced(ground);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef base = context(BlockRef.class);
    PlayerRef player = use.player();
    Timberfall timberfall = owned(Timberfall.ID, Timberfall.class);
    if (base == null || timberfall == null) {
      return Outcome.MISSED;
    }
    Config config = getConfig();
    Timberfall.Tree tree = Timberfall.tree(player, base, config.maxLogs);
    if (tree == null || tree.logs().isEmpty()) {
      return Outcome.MISSED;
    }
    Vec3 direction = flatLook(player);
    boolean wide = wide(base);
    int height = height(tree);
    int length = line(base, direction, height);
    Vec3 hinge = new Vec3(base.x() + 0.5D, base.y(), base.z() + 0.5D).add(direction.multiply(0.5D));
    Loc at = Loc.of(base.world(), hinge);
    int logs = Math.min(config.maxLogs, tree.logs().size());
    Fall fall = new Fall(player, use.level(), base, direction, length, logs, wide, hinge);
    grub(player, base);
    fall.rig = column(player, at, tree, direction, hinge);
    if (!timberfall.fell(player, base, (List<ItemRef> drops) -> collect(fall, drops))) {
      if (fall.rig != null) {
        fall.rig.close();
      }
      return Outcome.MISSED;
    }
    long cooldown = cooldownMillis(use.level());
    HudStatus.cooldown(player, this, cooldown);
    int ticks = config.leanTicks + config.fallTicks;
    ExcavationFidelity.cue(this, at, "widowmaker", FxArgs.builder().flag("land", false).vector("direction", direction)
            .integer("length", length).integer("lean", config.leanTicks).integer("ticks", ticks)
            .flag("wide", wide).id("block", tree.logType()).build(), FxPriority.COMBAT, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx.particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(DIRT)), 12,
                0D, 0.1D, 0D, 0.5D, 0.05D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 1F, 0.8F)
            .sound(Sounds.BLOCK_WOOD_BREAK, 0.8F, 0.6F));
    Runnable land = () -> land(fall, tree);
    if (!AdaptApi.scheduler().runAt(at, land, ticks)) {
      land.run();
    }
    return Outcome.QUIET;
  }

  /** Digs the roots out under the stump and fills the hole with dirt, so the ground stays level. */
  private void grub(PlayerRef player, BlockRef base) {
    for (int down = 1; down <= getConfig().rootDepth; down++) {
      BlockRef cell = base.relative(0, -down, 0);
      if (!ROOTS.contains(cell.type()) || XpProvenance.isPlayerPlaced(cell) || !canBlockBreak(player, cell.location())) {
        break;
      }
      cell.setType(DIRT, true);
    }
  }

  private void collect(Fall fall, List<ItemRef> drops) {
    synchronized (fall) {
      if (!fall.landed) {
        fall.cargo.addAll(drops);
        return;
      }
    }
    deliver(fall, drops);
  }

  private void deliver(Fall fall, List<ItemRef> drops) {
    PlayerRef player = fall.player;
    Loc from = Loc.of(fall.base.world(), fall.hinge.add(fall.direction.multiply(fall.length / 2D)).add(0D, 0.5D, 0D));
    for (ItemRef item : drops) {
      if (!player.isOnline()) {
        from.world().dropItemNaturally(from.position(), item);
      } else if (!ExcavationFidelity.pocket(player, item, from, null)) {
        safeGiveItem(player, item);
      }
    }
  }

  /** The tree lands: every creature on its line is crushed, knocked flat and shredded, then the logs come in. */
  private void land(Fall fall, Timberfall.Tree tree) {
    List<ItemRef> cargo;
    synchronized (fall) {
      fall.landed = true;
      cargo = new ArrayList<>(fall.cargo);
      fall.cargo.clear();
    }
    PlayerRef player = fall.player;
    Config config = getConfig();
    List<LivingRef> struck = player.isOnline() ? struck(fall) : List.of();
    double damage = crush(config, fall.level, fall.logs);
    for (LivingRef target : struck) {
      AdaptApi.scheduler().runEntity(target, () -> hit(player, target, damage, fall.level));
    }
    if (!struck.isEmpty()) {
      addStat(player, "excavation.widowmaker.crushed", struck.size());
    }
    Vec3 end = fall.hinge.add(fall.direction.multiply(fall.length));
    Loc at = Loc.of(fall.base.world(), fall.hinge);
    Id leaves = tree.leafType() == null ? Id.minecraft("oak_leaves") : tree.leafType();
    ExcavationFidelity.cue(this, at, "widowmaker", FxArgs.builder().flag("land", true).vector("direction", fall.direction)
            .integer("length", fall.length).integer("hits", struck.size()).flag("wide", fall.wide)
            .integer("ticks", LAND_CUE_TICKS)
            .id("block", tree.logType()).id("leaves", leaves).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(leaves)),
                3 * fall.length, end.x() - at.x(), end.y() - at.y() + 0.6D, end.z() - at.z(), 0.8D, 0.05D)
            .sound(BIG_FALL, 1F, 0.7F)
            .sound(Sounds.BLOCK_AZALEA_LEAVES_BREAK, 0.8F, 0.9F));
    if (fall.rig != null) {
      fall.rig.later(config.settleTicks, fall.rig::close);
    }
    deliver(fall, cargo);
  }

  private void hit(PlayerRef player, LivingRef target, double damage, int level) {
    Config config = getConfig();
    if (!target.isValid() || target.isDead()) {
      return;
    }
    if (target instanceof PlayerRef) {
      AbilityDamage.deal(target, Math.min(damage, config.playerDamageCap), player);
      target.addEffect(EffectInstance.of(SLOWNESS, config.knockdownTicks, config.playerSlowAmplifier));
      return;
    }
    AbilityDamage.deal(target, damage, player);
    if (target.isDead()) {
      return;
    }
    target.addEffect(EffectInstance.of(SLOWNESS, config.knockdownTicks, config.mobSlowAmplifier));
    Roots.daze(this, target, config.knockdownTicks, player);
    SunderingCleave cleave = owned(SunderingCleave.ID, SunderingCleave.class);
    if (cleave != null) {
      cleave.shredAt(player, target, config.sunderStacks, cleave.getShredPerStack(1), config.sunderStacks);
    }
  }

  /** Damage the tree deals: {@code perLog} for each log counted, up to the level's most. */
  static double crush(Config config, int level, int logs) {
    return Math.min(byLevel(config.maxDamageByLevel, level), byLevel(config.perLogDamageByLevel, level) * logs);
  }

  /** Creatures on the fall line, nearest the stump first, by the protection, ally and claim rules. */
  private List<LivingRef> struck(Fall fall) {
    PlayerRef player = fall.player;
    double half = (fall.wide ? getConfig().wideLineWidth : getConfig().lineWidth) / 2D;
    Vec3 start = fall.hinge.subtract(fall.direction.multiply(0.5D));
    Vec3 mid = start.add(fall.direction.multiply(fall.length / 2D));
    double reach = (fall.length / 2D) + half + 1D;
    List<LivingRef> struck = new ArrayList<>();
    for (EntityRef nearby : fall.base.world().nearbyEntities(mid, reach, reach, reach)) {
      if (!(nearby instanceof LivingRef living) || living.uuid().equals(player.uuid()) || living.isDead()
          || !onLine(start, fall.direction, fall.length, half, living.location().position())
          || !TargetRules.harmable(this, player, living)
          || (!(living instanceof PlayerRef) && TargetRules.claimed(living))) {
        continue;
      }
      struck.add(living);
    }
    struck.sort(Comparator.comparingDouble((LivingRef living) -> living.location().position().distanceSquared(start)));
    return struck;
  }

  static boolean onLine(Vec3 start, Vec3 direction, double length, double halfWidth, Vec3 at) {
    double dx = at.x() - start.x();
    double dz = at.z() - start.z();
    double along = (dx * direction.x()) + (dz * direction.z());
    double across = Math.abs((dx * direction.z()) - (dz * direction.x()));
    double dy = at.y() - start.y();
    return along >= 0D && along <= length + 0.5D && across <= halfWidth && dy >= -1.5D && dy <= 2D;
  }

  /**
   * Blocks the tree reaches along {@code direction} before the first solid block taller than one, up to
   * {@code height}; it falls through air and soft cover.
   */
  static int line(BlockRef base, Vec3 direction, int height) {
    WorldRef world = base.world();
    double x = base.x() + 0.5D;
    double z = base.z() + 0.5D;
    int reached = 0;
    for (int step = 1; step <= height; step++) {
      int cx = (int) Math.floor(x + direction.x() * step);
      int cz = (int) Math.floor(z + direction.z() * step);
      if (stops(world.blockAt(cx, base.y(), cz)) && stops(world.blockAt(cx, base.y() + 1, cz))) {
        break;
      }
      reached = step;
    }
    return reached;
  }

  private static boolean stops(BlockRef cell) {
    return cell.isSolid() && !ItemKinds.isLeaves(cell.type()) && !COVER.contains(cell.type());
  }

  /** Trunk height above the stump, in blocks, counting the stump. */
  static int height(Timberfall.Tree tree) {
    int top = tree.base().y();
    for (BlockRef log : tree.logs()) {
      top = Math.max(top, log.y());
    }
    return top - tree.base().y() + 1;
  }

  /** A two by two trunk, as huge jungle, dark oak and mangrove trees grow. */
  private static boolean wide(BlockRef base) {
    return AxeFelling.isWood(base.relative(1, 0, 0).type()) || AxeFelling.isWood(base.relative(-1, 0, 0).type())
        || AxeFelling.isWood(base.relative(0, 0, 1).type()) || AxeFelling.isWood(base.relative(0, 0, -1).type());
  }

  private static Vec3 flatLook(PlayerRef player) {
    Vec3 look = player.eyeLocation().direction();
    Vec3 flat = new Vec3(look.x(), 0D, look.z());
    if (flat.lengthSquared() < 1.0E-6D) {
      double yaw = Math.toRadians(player.location().yaw());
      return new Vec3(-Math.sin(yaw), 0D, Math.cos(yaw));
    }
    return flat.normalize();
  }

  /**
   * The tree as one rigid column of block displays hinged on the stump's far edge: it leans, then swings down along
   * {@code direction}. Every viewer sees it, since the real blocks are gone from the first tick.
   */
  private @Nullable DisplayRig column(PlayerRef player, Loc at, Timberfall.Tree tree, Vec3 direction, Vec3 hinge) {
    Config config = getConfig();
    int life = config.leanTicks + config.fallTicks + config.settleTicks + 2;
    DisplayRig rig = DisplayRig.open(this, at, 48D, life, FxKind.FUNCTIONAL, player, (PlayerRef viewer) -> true);
    if (rig == null) {
      return null;
    }
    List<BlockRef> cells = new ArrayList<>(tree.logs());
    cells.sort(Comparator.comparingInt(BlockRef::y));
    List<BlockRef> crown = new ArrayList<>(tree.leaves());
    crown.sort(Comparator.comparingDouble((BlockRef leaf) -> leaf.center().position().distanceSquared(hinge)));
    cells.addAll(crown);
    List<BlockDisplayRef> parts = new ArrayList<>();
    List<Vec3> offsets = new ArrayList<>();
    for (BlockRef cell : cells) {
      if (parts.size() >= MAX_PARTS) {
        break;
      }
      Vec3 offset = new Vec3(cell.x(), cell.y(), cell.z()).subtract(hinge);
      BlockDisplayRef part = rig.block(cell.type(), pose(offset, Quat.IDENTITY), null);
      if (part != null) {
        parts.add(part);
        offsets.add(offset);
      }
    }
    if (parts.isEmpty()) {
      rig.close();
      return null;
    }
    rig.reveal();
    Vec3 axis = Vec3.UP.cross(direction);
    turn(rig, parts, offsets, axis, Math.toRadians(config.leanDegrees), config.leanTicks, 0);
    int step = Math.max(1, config.fallTicks / FALL_STEPS);
    for (int index = 1; index <= FALL_STEPS; index++) {
      double angle = Math.toRadians(config.leanDegrees + (90D - config.leanDegrees) * index / FALL_STEPS);
      turn(rig, parts, offsets, axis, angle, step, config.leanTicks + step * (index - 1));
    }
    return rig;
  }

  private static void turn(DisplayRig rig, List<BlockDisplayRef> parts, List<Vec3> offsets, Vec3 axis, double angle,
                           int ticks, int delay) {
    Quat turn = Quat.axisAngle((float) axis.x(), (float) axis.y(), (float) axis.z(), (float) angle);
    Runnable apply = () -> {
      for (int index = 0; index < parts.size(); index++) {
        rig.pose(parts.get(index), pose(offsets.get(index), turn), ticks);
      }
    };
    if (delay <= 0) {
      apply.run();
    } else {
      rig.later(delay, apply);
    }
  }

  /** A block display whose corner sits at {@code offset} from the hinge, turned about the hinge by {@code turn}. */
  static Transform pose(Vec3 offset, Quat turn) {
    return new Transform(DisplayRig.rotate(turn, offset), turn, new Vec3(1D, 1D, 1D), Quat.IDENTITY);
  }

  /** One tree on its way down. */
  private static final class Fall {
    final PlayerRef player;
    final int level;
    final BlockRef base;
    final Vec3 direction;
    final int length;
    final int logs;
    final boolean wide;
    final Vec3 hinge;
    final List<ItemRef> cargo = new ArrayList<>();
    @Nullable DisplayRig rig;
    boolean landed;

    Fall(PlayerRef player, int level, BlockRef base, Vec3 direction, int length, int logs, boolean wide, Vec3 hinge) {
      this.player = player;
      this.level = level;
      this.base = base;
      this.direction = direction;
      this.length = length;
      this.logs = logs;
      this.wide = wide;
      this.hinge = hinge;
    }
  }

  @ConfigDescription("Sneak-right-click the lowest log of a natural tree with an axe to grub its roots and drop it the way you face onto everything in its line.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage each creature on the line takes per log of the tree, at levels 1, 2 and 3.", impact = "Higher values make tall trees deadlier.")
    double[] perLogDamageByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Most damage the tree deals to one creature at levels 1, 2 and 3.", impact = "Higher values let the biggest trees hit harder.")
    double[] maxDamageByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "Most logs a tree counts for its damage and its scan.", impact = "Higher values let bigger trees fall and hit harder.")
    int maxLogs = 24;
    @ConfigDoc(value = "Width of the fall line in blocks for a one block trunk.", impact = "Higher values catch creatures farther to the side.")
    double lineWidth = 1.5D;
    @ConfigDoc(value = "Width of the fall line in blocks for a two by two trunk.", impact = "Higher values catch more around huge trees.")
    double wideLineWidth = 2D;
    @ConfigDoc(value = "Most damage a player on the line takes.", impact = "Higher values make the tree stronger in PvP.")
    double playerDamageCap = 6D;
    @ConfigDoc(value = "Ticks a creature stays knocked flat: slowed and unable to attack.", impact = "Higher values keep the line out of the fight longer.")
    int knockdownTicks = 30;
    @ConfigDoc(value = "Slowness amplifier on knocked flat creatures; 2 is Slowness III.", impact = "Higher values hold them in place harder.")
    int mobSlowAmplifier = 2;
    @ConfigDoc(value = "Slowness amplifier on players on the line; 0 is Slowness I.", impact = "Higher values slow players more.")
    int playerSlowAmplifier = 0;
    @ConfigDoc(value = "Sunder stacks each creature on the line takes.", impact = "Higher values strip more armor.")
    int sunderStacks = 2;
    @ConfigDoc(value = "Ticks the tree leans and creaks before it falls.", impact = "Higher values give more warning to step aside.")
    int leanTicks = 8;
    @ConfigDoc(value = "Degrees the tree leans before it falls.", impact = "Higher values show the line more clearly.")
    double leanDegrees = 8D;
    @ConfigDoc(value = "Ticks the tree takes to swing down after the lean.", impact = "Higher values make a slower fall.")
    int fallTicks = 12;
    @ConfigDoc(value = "Ticks the fallen tree lies before it breaks apart.", impact = "Higher values leave it on the ground longer.")
    int settleTicks = 6;
    @ConfigDoc(value = "Most root blocks under the stump that are dug out and filled with dirt.", impact = "Higher values grub deeper roots.")
    int rootDepth = 3;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
