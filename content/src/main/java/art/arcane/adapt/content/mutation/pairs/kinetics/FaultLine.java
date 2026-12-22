package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.blocks.ExcavationFuel;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Kinetics leading Excavation, first ability: a landed smash on natural ground spends a little dirt, sand or gravel to
 * run a fault ahead along your facing. Everything on it is thrown up and takes a share of the smash, counted from at
 * most a capped fall; soft ground throws twice as high. No block changes.
 */
public final class FaultLine extends PairAbility<FaultLine.Config> {
  static final Id CUE = Id.adapt("kinetics/fault_line");
  private static final Id GRIND = Id.minecraft("block.rooted_dirt.break");
  private static final double FOOT_REACH = 1.5D;
  private static final double PLAIN_RISE = 0.35D;
  private static final int PLAIN_PARTS = 6;
  /** Ticks the heaved ground takes to settle after the fault's front passes. */
  private static final int SETTLE_TICKS = 10;
  private static final Vec3 PLAIN_SIZE = new Vec3(0.9D, 0.5D, 0.9D);
  private static final Vec3 PLAIN_PIVOT = new Vec3(0.5D, 0D, 0.5D);

  public FaultLine(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rooted_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lengthByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().fuelByLevel, level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p == null || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, e.target(), p.location(), false, new Smash(p.fallDistance(), e.target()));
  }

  @Override
  public Outcome run(BlockUse use) {
    Smash smash = context(Smash.class);
    PlayerRef p = use.player();
    Config c = getConfig();
    BlockRef start = KineticsKit.ground(p);
    if (smash == null || !start.isSolid() || XpProvenance.wasPlaced(start)) {
      return Outcome.MISSED;
    }
    Vec3 facing = Vec3.fromRotation(p.location().yaw(), 0F).withY(0D).normalize();
    List<BlockRef> line = line(start, p.location().position(), facing, byLevel(c.lengthByLevel, use.level()));
    if (line.isEmpty()) {
      return Outcome.MISSED;
    }
    int cost = byLevel(c.fuelByLevel, use.level());
    ExcavationFuel fuel = PairAbility.owned(FuelBlock.id(SkillExcavation.ID), ExcavationFuel.class);
    if (fuel == null || !fuel.spend(p, this, cost)) {
      return Outcome.MISSED;
    }
    double counted = Math.min(Math.max(0D, smash.fall()), c.fallCap);
    double share = byLevel(c.shareByLevel, use.level());
    ItemRef weapon = p.inventory().mainHand();
    Loc origin = p.location();
    for (LivingRef foe : KineticsKit.foes(this, p, origin, line.size() + c.width, KineticsKit.MAX_CREATURES)) {
      int segment = segment(foe, origin.position(), facing, line);
      if (segment < 0 || (smash.target() != null && foe.uuid().equals(smash.target().uuid())) || !TargetRules.harmable(this, p, foe)) {
        continue;
      }
      double full = MaceSmash.damageFor(weapon, counted, foe);
      double damage = foe instanceof PlayerRef ? Math.min(full * Math.min(share, c.playerShare), c.playerCap) : full * share;
      double lift = c.liftBlocks * (KineticsKit.soft(line.get(segment).type()) ? c.softLiftMultiplier : 1D);
      boolean movable = foe instanceof PlayerRef || TargetRules.movable(p, foe);
      long delay = Math.max(1L, (long) Math.ceil((segment + 1D) / c.blocksPerTick));
      AdaptApi.scheduler().runEntity(foe, () -> heave(p, foe, damage, movable ? lift : 0D), delay);
    }
    show(p, start, facing, line);
    return Outcome.QUIET;
  }

  /**
   * The surface blocks of the fault, one per block along {@code facing} from {@code from}, at most {@code length}; it
   * stops at the first column with no natural solid top within a block of the last one.
   */
  static List<BlockRef> line(BlockRef start, Vec3 from, Vec3 facing, int length) {
    List<BlockRef> line = new ArrayList<>();
    int y = start.pos().y();
    for (int step = 1; step <= length; step++) {
      Vec3 at = from.add(facing.multiply(step));
      BlockRef top = surface(start, (int) Math.floor(at.x()), y, (int) Math.floor(at.z()));
      if (top == null || XpProvenance.wasPlaced(top)) {
        break;
      }
      line.add(top);
      y = top.pos().y();
    }
    return line;
  }

  /** The solid block with open space above it at column x, z, within one block of {@code y}; null when none. */
  static @Nullable BlockRef surface(BlockRef any, int x, int y, int z) {
    for (int dy = 1; dy >= -1; dy--) {
      BlockRef block = any.world().blockAt(x, y + dy, z);
      if (block.isSolid() && !block.relative(0, 1, 0).isSolid()) {
        return block;
      }
    }
    return null;
  }

  /** The index of the fault block {@code foe} stands on, or -1 when it is off the line. */
  private int segment(LivingRef foe, Vec3 origin, Vec3 facing, List<BlockRef> line) {
    Vec3 offset = foe.location().position().subtract(origin);
    double along = offset.dot(facing);
    Vec3 level = offset.withY(0D).subtract(facing.multiply(along));
    if (along < 0.5D || along > line.size() + 0.5D || level.length() > getConfig().width * 0.5D) {
      return -1;
    }
    int segment = Math.max(0, Math.min(line.size() - 1, (int) Math.ceil(along - 0.5D) - 1));
    double feet = line.get(segment).pos().y() + 1D;
    return Math.abs(foe.location().y() - feet) <= FOOT_REACH ? segment : -1;
  }

  private void heave(PlayerRef p, LivingRef foe, double damage, double lift) {
    if (!foe.isValid() || foe.isDead()) {
      return;
    }
    AbilityDamage.deal(foe, damage, p);
    if (lift > 0D) {
      Vec3 velocity = foe.velocity();
      foe.setVelocity(new Vec3(velocity.x(), ThreshingWind.launchSpeed(lift), velocity.z()));
    }
  }

  /** The ground heaves along the fault with its break crumbs and a deep earth grind. */
  private void show(PlayerRef p, BlockRef start, Vec3 facing, List<BlockRef> line) {
    Loc floor = start.location().add(0.5D, 1D, 0.5D);
    Vec3 span = line.get(line.size() - 1).location().add(0.5D, 1D, 0.5D).position().subtract(floor.position());
    int ticks = (int) Math.ceil(line.size() / getConfig().blocksPerTick);
    cue(floor, new FxCue(CUE, KineticsKit.args(this).vector("direction", facing).number("length", line.size())
            .number("width", getConfig().width).id("block", start.type()).integer("ticks", ticks + SETTLE_TICKS).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          fx.line(Particles.blockCrack(start.state()), span.x(), span.y(), span.z(), line.size() * 2)
              .sound(GRIND, 0.9F, 0.7F);
          plainHeave(p, floor, line, ticks);
        });
  }

  /** Viewers without cues see a few blocks of the line's own ground rise and settle as the fault runs past. */
  private void plainHeave(PlayerRef p, Loc floor, List<BlockRef> line, int ticks) {
    int life = ticks + SETTLE_TICKS;
    DisplayRig rig = DisplayRig.open(this, floor, 32D, life + 2, FxKind.AESTHETIC, p, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    int stride = Math.max(1, line.size() / PLAIN_PARTS);
    for (int i = 0; i < line.size(); i += stride) {
      BlockRef block = line.get(i);
      Vec3 at = block.location().add(0.05D, 0.5D, 0.05D).position().subtract(floor.position());
      int start = (int) Math.ceil((i + 1D) / getConfig().blocksPerTick);
      RigTimeline.Pose rise = (int tick) -> {
        double t = Math.max(0D, Math.min(1D, (tick - start) / 8D));
        return DisplayRig.pinned(at.add(0D, PLAIN_RISE * Math.sin(t * Math.PI), 0D), Quat.IDENTITY, PLAIN_SIZE, PLAIN_PIVOT);
      };
      BlockDisplayRef part = rig.block(block.type(), rise.at(0), null);
      if (part != null) {
        RigTimeline.on(rig, 1).length(life).motion(part, rise).start();
      }
    }
  }

  /** The fall the smash landed with and the creature it hit. */
  private record Smash(double fall, @Nullable LivingRef target) {
  }

  @ConfigDescription("A landed mace smash on natural ground spends dirt, sand or gravel to send a fault line ahead that throws up everything on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fault length at levels 1, 2 and 3, in blocks.", impact = "Higher values reach foes farther ahead.")
    int[] lengthByLevel = {6, 9, 12};
    @ConfigDoc(value = "Fault width, in blocks.", impact = "Higher values catch foes farther to the sides.")
    double width = 3D;
    @ConfigDoc(value = "Dirt, sand or gravel spent per fault at levels 1, 2 and 3.", impact = "Higher values cost more earth.")
    int[] fuelByLevel = {2, 3, 4};
    @ConfigDoc(value = "Share of the smash damage each creature on the fault takes at levels 1, 2 and 3.", impact = "Higher values hurt the back line more.")
    double[] shareByLevel = {0.5D, 0.65D, 0.8D};
    @ConfigDoc(value = "Most blocks of fall the fault's damage counts.", impact = "Higher values let tall smashes send harder faults.")
    double fallCap = 10D;
    @ConfigDoc(value = "Most share of the smash a player on the fault takes.", impact = "Higher values make the fault deadlier in PvP.")
    double playerShare = 0.4D;
    @ConfigDoc(value = "Most damage a player on the fault takes.", impact = "Higher values make the fault deadlier in PvP.")
    double playerCap = 8D;
    @ConfigDoc(value = "How high the fault throws creatures, in blocks.", impact = "Higher values throw them higher.")
    double liftBlocks = 1.5D;
    @ConfigDoc(value = "How many times as high soft ground throws.", impact = "Higher values make dirt, sand and gravel hurl harder.")
    double softLiftMultiplier = 2D;
    @ConfigDoc(value = "How fast the fault runs, in blocks per tick.", impact = "Higher values reach the far end sooner.")
    double blocksPerTick = 2D;
  }
}
