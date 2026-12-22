package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.mutation.pairs.Earthworks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Excavation leading Agility, second ability: sprinting with a shovel at a bank of natural soft ground two or more
 * blocks high digs the corridor ahead before the body reaches it, by ping, so the run never meets the face. From level
 * 2 a look up cuts a rising stair. Drops go to the inventory; a full pack stops the run, or with Spoil set to Discard
 * plain soil is thrown away instead. No item ever lands on the ground.
 */
public final class PloughRun extends PairAbility<PloughRun.Config> {
  public static final Id KERNEL = Id.adapt("excavation/plough_run");
  private static final Id OWNER = Id.adapt("excavation/plough_run");
  private static final double TICK_MILLIS = 50D;
  private static final Set<String> PLAIN_SOIL = Set.of("dirt", "coarse_dirt", "sand", "red_sand", "gravel",
      "snow", "snowball", "mud");
  private static final Set<String> SANDY = Set.of("sand", "red_sand", "soul_sand", "snow", "snow_block");
  /** What happens to plain soil when the pack is full. */
  public enum Spoil {
    KEEP,
    DISCARD
  }

  public static final PlayerPreference<Spoil> SPOIL = PlayerPreference.of("spoil", Spoil.class, Spoil.KEEP);
  private final MotionGrant kernel = MotionGrant.of(KERNEL);
  private final Map<UUID, Run> runs = playerState();

  /** One sprint's dig: the block budget left, the cells being cut and whether the pack stopped it. */
  private static final class Run {
    private double budget;
    private boolean full;
    private final Set<BlockPos> cutting = new LinkedHashSet<>();

    private Run(double budget) {
      this.budget = budget;
    }
  }

  /** The cells one tick cuts, from the face nearest the body outward. */
  private record Cut(List<BlockRef> cells, BlockRef face) {
  }

  public PloughRun(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sand"));
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SPOIL);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    kernel.clear(OWNER);
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level) + " x " + byLevel(getConfig().heightByLevel, level), 1);
    statLore(v, onOff(level >= getConfig().stairFromLevel), 2);
    statLore(v, Format.f(byLevel(getConfig().blocksPerSecondByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    int level = getActiveLevel(p);
    boolean running = level > 0 && p.isSprinting() && p.vehicle() == null && !p.isInWater() && !p.isFlying()
        && !p.isGliding() && ShovelInHand.resolve(p) != null;
    if (MotionGrant.live()) {
      kernel.sync(p, OWNER, running ? new MotionTuning(level, Map.of("speed", getConfig().sprintSpeed, "rock", 0D))
          : new MotionTuning(0, Map.of()));
    }
    if (!running) {
      runs.remove(p.uuid());
      return;
    }
    Run run = runs.computeIfAbsent(p.uuid(), (UUID id) -> new Run(faceCells(level)));
    double perTick = byLevel(getConfig().blocksPerSecondByLevel, level) * TICK_MILLIS / 1000D;
    run.budget = Math.min(Math.max(faceCells(level), perTick), run.budget + perTick);
    Cut cut = plan(p, run, level);
    if (cut != null) {
      fire(p, null, cut.face().center(), false, cut);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    runs.remove(e.player().uuid());
  }

  /** With Spoil on Discard, plain soil from a run's cut that has no room is thrown away before it can drop. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef p = e.player();
    Run run = p == null ? null : runs.get(p.uuid());
    if (run == null || !BonusBreaks.isActive(p) || !run.cutting.contains(e.block().pos())
        || preference(p, SPOIL) != Spoil.DISCARD) {
      return;
    }
    Iterator<ItemEntityRef> items = e.items().iterator();
    while (items.hasNext()) {
      ItemEntityRef entity = items.next();
      ItemRef item = entity.item();
      if (item != null && plainSoil(item.type()) && p.inventory().remainingAfterAdd(item) > 0) {
        entity.remove();
        items.remove();
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Cut cut = context(Cut.class);
    Run run = runs.get(use.player().uuid());
    if (cut == null || run == null) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    for (BlockRef cell : cut.cells()) {
      run.cutting.add(cell.pos());
    }
    if (!Earthworks.dig(this, p, cut.cells(), new Earthworks.Rules(false, false, getConfig().durabilityPerBlock,
        cut.cells().size()), (BuildResult result) -> {
      for (BlockRef cell : cut.cells()) {
        run.cutting.remove(cell.pos());
      }
    })) {
      for (BlockRef cell : cut.cells()) {
        run.cutting.remove(cell.pos());
      }
      return Outcome.MISSED;
    }
    run.budget -= cut.cells().size();
    BlockRef face = cut.face();
    Loc at = p.location();
    Vec3 flat = flat(at);
    boolean sandy = SANDY.contains(face.type().path());
    Id sound = sandy ? Sounds.BLOCK_SAND_BREAK : Sounds.BLOCK_GRAVEL_BREAK;
    ExcavationFidelity.cue(this, face.center(), "plough_run", FxArgs.builder().id("block", face.type()).id("sound", sound)
            .vector("direction", flat).vector("feet", at.position()).build(), FxPriority.TRAIL,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(face.state()), 6, -flat.x() * 0.4D, 0.4D, -flat.z() * 0.4D, 0.3D, 0.05D)
            .sound(sound, 0.4F, 1.0F));
    return Outcome.QUIET;
  }

  /**
   * The cells this tick cuts: the first face of natural soft ground at least {@code minFaceHeight} high within the
   * lead, the corridor's width and height across it, while the budget and the pack allow. Null when nothing is cut.
   */
  private @Nullable Cut plan(PlayerRef p, Run run, int level) {
    Loc at = p.location();
    Vec3 flat = flat(at);
    if (flat.lengthSquared() < 1.0E-6D) {
      return null;
    }
    boolean stair = level >= getConfig().stairFromLevel && at.pitch() <= -getConfig().stairPitch;
    int lead = lead(Math.max(getConfig().sprintSpeed, Math.hypot(p.velocity().x(), p.velocity().z())),
        p.pingMillis(), getConfig().maxLeadBlocks);
    int width = byLevel(getConfig().widthByLevel, level);
    int height = byLevel(getConfig().heightByLevel, level) + (stair ? 1 : 0);
    Vec3 side = new Vec3(-flat.z(), 0D, flat.x());
    ItemRef tool = p.inventory().mainHand();
    Map<Id, Integer> planned = new HashMap<>();
    for (int distance = 1; distance <= lead; distance++) {
      int base = at.blockY() + (stair ? distance / 2 : 0);
      Vec3 middle = at.position().add(flat.multiply(distance));
      BlockRef face = at.world().blockAt((int) Math.floor(middle.x()), base, (int) Math.floor(middle.z()));
      if (!face.isSolid()) {
        continue;
      }
      if (!bank(face)) {
        return null;
      }
      List<BlockRef> cells = new ArrayList<>();
      for (int across = -(width / 2); across <= width / 2; across++) {
        Vec3 column = middle.add(side.multiply(across));
        for (int up = 0; up < height; up++) {
          BlockRef cell = at.world().blockAt((int) Math.floor(column.x()), base + up, (int) Math.floor(column.z()));
          if (cell.isSolid() && cuttable(cell) && !run.cutting.contains(cell.pos()) && cells.size() < run.budget) {
            if (!room(p, run, cell, tool, planned)) {
              return cells.isEmpty() ? null : new Cut(List.copyOf(cells), face);
            }
            cells.add(cell);
          }
        }
      }
      return cells.isEmpty() ? null : new Cut(List.copyOf(cells), face);
    }
    return null;
  }

  /** A face is a bank of natural soft ground at least {@code minFaceHeight} blocks high; a lower rise is stepped. */
  private boolean bank(BlockRef face) {
    for (int up = 0; up < getConfig().minFaceHeight; up++) {
      if (!cuttable(face.relative(0, up, 0))) {
        return false;
      }
    }
    return true;
  }

  private static boolean cuttable(BlockRef cell) {
    return cell.isSolid() && ExcavationBlocks.isShovelable(cell.type()) && !XpProvenance.isPlayerPlaced(cell);
  }

  /**
   * Whether the cell's drops fit the pack along with the cells already planned. When they do not, Spoil on Discard
   * still cuts a cell whose only overflow is plain soil; anything else stops the run and the HUD says the pack is full.
   */
  private boolean room(PlayerRef p, Run run, BlockRef cell, ItemRef tool, Map<Id, Integer> planned) {
    boolean discard = preference(p, SPOIL) == Spoil.DISCARD;
    for (ItemRef drop : cell.drops(tool, p)) {
      int amount = planned.getOrDefault(drop.type(), 0) + drop.amount();
      ItemRef total = drop.copy();
      total.setAmount(amount);
      if (p.inventory().remainingAfterAdd(total) > 0 && !(discard && plainSoil(drop.type()))) {
        if (!run.full) {
          run.full = true;
          HudStatus.show(p, TextFormat.RED + Text.key(PairMessages.signatureKey(getSlot()) + ".pack_full").resolve(p));
        }
        return false;
      }
      planned.put(drop.type(), amount);
    }
    run.full = false;
    return true;
  }

  static boolean plainSoil(Id type) {
    return type.isMinecraft() && PLAIN_SOIL.contains(type.path());
  }

  /** Blocks ahead to cut so the server is done before a client {@code pingMillis} behind reaches them. */
  static int lead(double blocksPerTick, int pingMillis, int maxLead) {
    int ahead = (int) Math.ceil(blocksPerTick * (Math.max(0, pingMillis) + TICK_MILLIS) / TICK_MILLIS);
    return Math.max(1, Math.min(maxLead, ahead));
  }

  private int faceCells(int level) {
    return byLevel(getConfig().widthByLevel, level) * (byLevel(getConfig().heightByLevel, level) + 1);
  }

  private static Vec3 flat(Loc at) {
    double yaw = Math.toRadians(at.yaw());
    return new Vec3(-Math.sin(yaw), 0D, Math.cos(yaw));
  }

  @ConfigDescription("Sprint at a bank of soft ground with a shovel and run straight through it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Corridor width at levels 1, 2 and 3, in blocks.", impact = "Higher values cut wider corridors.")
    int[] widthByLevel = {1, 3, 3};
    @ConfigDoc(value = "Corridor height at levels 1, 2 and 3, in blocks.", impact = "Higher values cut taller corridors.")
    int[] heightByLevel = {2, 2, 3};
    @ConfigDoc(value = "Most blocks cut per second at levels 1, 2 and 3.", impact = "Higher values keep up with faster runs; lower values ease server load.")
    double[] blocksPerSecondByLevel = {24D, 36D, 48D};
    @ConfigDoc(value = "Least height of a soft face that is cut, in blocks; lower rises are stepped over.", impact = "Lower values also cut small rises.")
    int minFaceHeight = 2;
    @ConfigDoc(value = "Level from which looking up cuts a rising stair.", impact = "Lower values unlock the stair sooner.")
    int stairFromLevel = 2;
    @ConfigDoc(value = "Upward look in degrees that cuts a stair instead of a level corridor.", impact = "Lower values cut stairs with a smaller look up.")
    double stairPitch = 20D;
    @ConfigDoc(value = "Most blocks ahead of the body the cut reaches to cover ping.", impact = "Higher values cover laggier players but cut farther ahead.")
    int maxLeadBlocks = 3;
    @ConfigDoc(value = "Speed counted for a sprint that is not moving yet, in blocks per tick.", impact = "Higher values cut farther ahead from a standing start.")
    double sprintSpeed = 0.28D;
    @ConfigDoc(value = "Shovel durability each cut block costs.", impact = "Higher values wear the shovel faster.")
    int durabilityPerBlock = 1;
  }
}
