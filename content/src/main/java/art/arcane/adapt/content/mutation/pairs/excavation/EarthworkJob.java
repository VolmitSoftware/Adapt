package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemJob;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One golem's share of an Earthwork Crew plan. It walks the staked square column by column: soft natural ground above
 * the plane is cut top down into the golem's home chest, and holes at or below the plane are filled from that chest.
 * The cursor is saved with the plan, so a golem that wakes after a restart picks up where it stopped.
 */
final class EarthworkJob implements GolemJob {
  static final Id KIND = Id.adapt("excavation/earthwork_crew");
  private static final String SEPARATOR = ";";
  private static final int FIELDS = 7;
  private static final String CHANNEL_KEY = "crew";
  private static final double OUTLINE_THICKNESS = 0.06D;
  private static final Id FARMLAND = Id.minecraft("farmland");
  private static final Id AIR = Id.minecraft("air");

  /** The staked square and the height of the plane it settles at. */
  record Plan(UUID world, int minX, int maxX, int minZ, int maxZ, int height) {
    int width() {
      return maxX - minX + 1;
    }

    int columns() {
      return width() * (maxZ - minZ + 1);
    }
  }

  private enum Op {
    DONE, STARVED, REFUSED, FULL, NO_CHEST
  }

  private record Work(BlockRef cell, boolean cut) {
  }

  private final EarthworkCrew ability;
  private final Plan plan;
  private int cursor;
  private double budget;
  private boolean passWorked = true;
  private boolean passStarved;
  private boolean waiting;
  private int steps;
  private int cues;

  EarthworkJob(EarthworkCrew ability, Plan plan, int cursor) {
    this.ability = ability;
    this.plan = plan;
    this.cursor = Math.max(0, Math.min(Math.max(0, plan.columns() - 1), cursor));
  }

  static EarthworkJob load(EarthworkCrew ability, String text) {
    String[] part = text.split(SEPARATOR);
    if (part.length != FIELDS) {
      throw new IllegalArgumentException("Unreadable earthwork plan: " + text);
    }
    Plan plan = new Plan(UUID.fromString(part[0]), Integer.parseInt(part[1]), Integer.parseInt(part[2]),
        Integer.parseInt(part[3]), Integer.parseInt(part[4]), Integer.parseInt(part[5]));
    return new EarthworkJob(ability, plan, Integer.parseInt(part[6]));
  }

  Plan plan() {
    return plan;
  }

  @Override
  public Id kind() {
    return KIND;
  }

  @Override
  public String save() {
    return String.join(SEPARATOR, plan.world().toString(), String.valueOf(plan.minX()), String.valueOf(plan.maxX()),
        String.valueOf(plan.minZ()), String.valueOf(plan.maxZ()), String.valueOf(plan.height()), String.valueOf(cursor));
  }

  @Override
  public boolean step(GolemHandle golem, PlayerRef owner) {
    EarthworkCrew.Config config = ability.getConfig();
    int level = ability.getActiveLevel(owner);
    WorldRef world = AdaptApi.platform().host().world(plan.world());
    if (level <= 0 || world == null) {
      ability.release(golem);
      return true;
    }
    ability.heartbeat(golem, owner);
    steps++;
    if (!inRange(owner, golem, config.rangeBlocks)) {
      return false;
    }
    if (steps % Math.max(1, config.outlineSteps) == 1) {
      outline(owner, world, config);
    }
    if (waiting && steps % Math.max(1, config.recheckSteps) != 0) {
      return false;
    }
    double rate = EarthworkCrew.byLevel(config.blocksPerSecondByLevel, level);
    budget = Math.min(budget + rate * config.secondsPerStep, Math.max(1D, rate));
    int worked = 0;
    int scanned = 0;
    Op blocked = null;
    waiting = false;
    while (budget >= 1D && scanned < Math.max(1, config.columnsPerStep)) {
      boolean finished = true;
      for (Work work : column(owner, world, config)) {
        if (budget < 1D) {
          finished = false;
          break;
        }
        Op result = apply(owner, golem, work, config);
        if (result == Op.DONE) {
          budget -= 1D;
          worked++;
          passWorked = true;
        } else if (result == Op.STARVED) {
          passStarved = true;
        } else if (result == Op.FULL || result == Op.NO_CHEST) {
          blocked = result;
          finished = false;
          break;
        }
      }
      if (blocked != null) {
        break;
      }
      if (!finished) {
        break;
      }
      scanned++;
      cursor++;
      if (cursor >= plan.columns()) {
        cursor = 0;
        if (!passWorked && !passStarved) {
          return done(owner, golem);
        }
        waiting = !passWorked;
        passWorked = false;
        passStarved = false;
        if (waiting) {
          break;
        }
      }
    }
    if (blocked != null) {
      waiting = true;
      HudStatus.show(owner, TextFormat.RED + ability.text(owner, blocked == Op.FULL ? "chest_full" : "no_chest"));
    }
    if (worked > 0) {
      show(owner, golem, world, worked);
    }
    return false;
  }

  private boolean done(PlayerRef owner, GolemHandle golem) {
    ability.release(golem);
    HudStatus.show(owner, TextFormat.GRAY + ability.text(owner, "done"));
    return true;
  }

  private boolean inRange(PlayerRef owner, GolemHandle golem, double range) {
    Loc at = owner.location();
    MobRef body = golem.entity();
    if (at.world() == null || !at.world().uid().equals(plan.world()) || body == null || !body.isValid()) {
      return false;
    }
    double centerX = (plan.minX() + plan.maxX()) / 2D + 0.5D;
    double centerZ = (plan.minZ() + plan.maxZ()) / 2D + 0.5D;
    double dx = at.x() - centerX;
    double dz = at.z() - centerZ;
    return dx * dx + dz * dz <= range * range;
  }

  private BlockRef surface(WorldRef world, int index) {
    int width = plan.width();
    return world.blockAt(plan.minX() + index % width, plan.height(), plan.minZ() + index / width);
  }

  /** The cuts of the cursor's column, top down, then its fills, bottom up. Empty when the column is not loaded. */
  private List<Work> column(PlayerRef owner, WorldRef world, EarthworkCrew.Config config) {
    BlockRef surface = surface(world, cursor);
    List<Work> work = new ArrayList<>();
    if (!AdaptApi.scheduler().owns(surface.location())) {
      return work;
    }
    if (!ExcavationBlocks.isShovelable(surface.relative(0, config.depth + 1, 0).type())) {
      for (int dy = config.depth; dy >= 1; dy--) {
        BlockRef block = surface.relative(0, dy, 0);
        if (soft(owner, block)) {
          work.add(new Work(block, true));
        } else if (!block.isAir() && !block.isReplaceable()) {
          break;
        }
      }
    }
    if (!work.isEmpty()) {
      return work;
    }
    List<BlockRef> hole = new ArrayList<>();
    for (int dy = 0; dy < config.depth; dy++) {
      BlockRef block = surface.relative(0, -dy, 0);
      if (!block.isAir() && !block.isReplaceable()) {
        break;
      }
      hole.add(block);
    }
    if (hole.isEmpty()) {
      return work;
    }
    BlockRef floor = hole.getLast().relative(0, -1, 0);
    if (floor.isAir() || floor.isReplaceable()) {
      return work;
    }
    for (int index = hole.size() - 1; index >= 0; index--) {
      work.add(new Work(hole.get(index), false));
    }
    return work;
  }

  private boolean soft(PlayerRef owner, BlockRef block) {
    Id type = block.type();
    return ExcavationBlocks.softFor(owner, type) && !FARMLAND.equals(type) && !Mutations.farmed(block)
        && !XpProvenance.isPlayerPlaced(block);
  }

  private Op apply(PlayerRef owner, GolemHandle golem, Work work, EarthworkCrew.Config config) {
    BlockRef cell = work.cell();
    if (work.cut()) {
      if (!soft(owner, cell) || !ability.canBlockBreak(owner, cell.location())) {
        return Op.REFUSED;
      }
      if (golem.homeInventory() == null) {
        return Op.NO_CHEST;
      }
      List<ItemRef> drops = new ArrayList<>(cell.drops(null, null));
      if (!stored(golem, drops)) {
        return Op.FULL;
      }
      cell.setType(AIR, true);
      return Op.DONE;
    }
    if (!(cell.isAir() || cell.isReplaceable()) || !ability.canBlockPlace(owner, cell.location())) {
      return Op.REFUSED;
    }
    if (golem.homeInventory() == null) {
      return Op.NO_CHEST;
    }
    for (String material : config.fillMaterials) {
      Id type = Id.minecraft(material);
      BlockStateRef state = AdaptApi.platform().host().items().blockState(type);
      if (state != null && golem.takeHome(type, 1) == 1) {
        cell.setType(type, true);
        return Op.DONE;
      }
    }
    return Op.STARVED;
  }

  /** Puts every drop in the home chest or none of them: a stack that does not fit is taken back out. */
  private static boolean stored(GolemHandle golem, List<ItemRef> drops) {
    List<ItemRef> moved = new ArrayList<>();
    for (ItemRef drop : drops) {
      if (drop == null || drop.isEmpty()) {
        continue;
      }
      int put = golem.depositHome(List.of(drop));
      if (put > 0) {
        moved.add(drop.copyWithAmount(put));
      }
      if (put < drop.amount()) {
        for (ItemRef back : moved) {
          golem.takeHome(back.type(), back.amount());
        }
        return false;
      }
    }
    return true;
  }

  private void show(PlayerRef owner, GolemHandle golem, WorldRef world, int worked) {
    MobRef body = golem.entity();
    body.swingHand(Hand.MAIN_HAND);
    if (cues++ % Math.max(1, ability.getConfig().cueEverySteps) != 0) {
      return;
    }
    BlockRef surface = surface(world, Math.max(0, cursor - 1));
    Vec3 toward = surface.center().position().subtract(body.location().position());
    BlockRef ground = surface.relative(0, -1, 0);
    ExcavationFidelity.cue(ability, body, "earthwork_crew", FxArgs.builder().id("block", ground.type())
            .vector("direction", toward.lengthSquared() < 1.0E-6D ? Vec3.UP : toward.normalize()).integer("blocks", worked).build(),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(ground.state()), 6, 0, 1.2D, 0, 0.5D, 0.05D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.5F, 0.9F));
  }

  /** The plan's square as four faint lines on the plane, drawn for the owner alone. */
  private void outline(PlayerRef owner, WorldRef world, EarthworkCrew.Config config) {
    BlockStateRef glass = AdaptApi.platform().host().items().blockState(Id.minecraft("glass"));
    if (glass == null) {
      return;
    }
    double y = plan.height() + 1D;
    double west = plan.minX();
    double east = plan.maxX() + 1D;
    double north = plan.minZ();
    double south = plan.maxZ() + 1D;
    String channel = ability.getId().toString();
    int ticks = config.outlineTicks;
    ViewerDisplayPort displays = ViewerDisplayPort.current();
    displays.showLine(channel, CHANNEL_KEY + "-n", owner, new Loc(world, west, y, north), new Loc(world, east, y, north), glass,
        EarthworkCrew.OUTLINE, OUTLINE_THICKNESS, ticks);
    displays.showLine(channel, CHANNEL_KEY + "-s", owner, new Loc(world, west, y, south), new Loc(world, east, y, south), glass,
        EarthworkCrew.OUTLINE, OUTLINE_THICKNESS, ticks);
    displays.showLine(channel, CHANNEL_KEY + "-w", owner, new Loc(world, west, y, north), new Loc(world, west, y, south), glass,
        EarthworkCrew.OUTLINE, OUTLINE_THICKNESS, ticks);
    displays.showLine(channel, CHANNEL_KEY + "-e", owner, new Loc(world, east, y, north), new Loc(world, east, y, south), glass,
        EarthworkCrew.OUTLINE, OUTLINE_THICKNESS, ticks);
  }
}
