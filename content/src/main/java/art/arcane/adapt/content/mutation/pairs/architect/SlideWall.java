package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RecentStep;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Agility, third ability: the slide input (sprint, then sneak) with a block stack in hand raises a
 * wall of that block across your path behind you. It stands a few seconds and folds back into your inventory; broken
 * pieces drop nothing and come back too. Blocks still out are owed in the player file, so a crash or logout returns
 * them on the next join.
 */
public final class SlideWall extends PairAbility<SlideWall.Config> {
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "slide_wall");
  private final MutationStore.PlayerSlot<List<String>> owed = MutationStore.player(this, "owed", DataCodecs.STRING_LIST, 2048);
  private final Map<UUID, Long> lastSprint = playerState();
  private final Map<UUID, Boolean> rising = playerState();

  public SlideWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone_wall"));
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    terrain.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level) + " x " + byLevel(getConfig().heightByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().lastsMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (e.player().isSprinting()) {
      lastSprint.put(e.player().uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking() || !RecentStep.grounded(player) || getActiveLevel(player) <= 0 || rising.containsKey(player.uuid())
        || !sprinted(player) || ArchitectBuilds.placedState(player.inventory().mainHand()) == null || !readyToFire(player)) {
      return;
    }
    Vec3 look = player.location().direction().withY(0D);
    if (look.lengthSquared() < 1.0E-6D) {
      return;
    }
    Vec3 heading = ArchitectPlain.dominant(look, false);
    rising.put(player.uuid(), true);
    AdaptApi.scheduler().runEntity(player, () -> {
      rising.remove(player.uuid());
      fire(player, null, player.location(), false, heading);
    }, getConfig().riseDelayTicks);
  }

  @Handle
  public void on(PlayerJoinEvent e) {
    PlayerRef player = e.player();
    if (terrain.live(player) == 0 && owed.get(player) != null) {
      for (Map.Entry<Id, Integer> debt : read(owed.get(player)).entrySet()) {
        Erasing.giveBack(player, debt.getKey(), player.world().blockAt(player.location()), debt.getValue());
      }
      owed.clear(player);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 heading = context(Vec3.class);
    ItemRef hand = player.inventory().mainHand();
    BlockStateRef state = ArchitectBuilds.placedState(hand);
    if (heading == null || state == null) {
      return Outcome.MISSED;
    }
    boolean pays = player.gameMode().isSurvivalLike();
    List<BlockRef> cells = cells(player, heading, use.level());
    if (pays && cells.size() > hand.amount()) {
      cells = cells.subList(0, hand.amount());
    }
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>(cells.size());
    for (BlockRef cell : cells) {
      clear(player, cell, heading);
      changes.add(new TemporaryTerrain.BlockChange(cell, state));
    }
    Id type = state.placementItem();
    UUID owner = player.uuid();
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, getConfig().playerGap, true, true,
        (BlockRef broken) -> returned(owner, type, broken, pays ? 1 : 0));
    int lifeTicks = ticks(byLevel(getConfig().lastsMillisByLevel, use.level()));
    TemporaryTerrain.Lease lease = terrain.place(player, changes, lifeTicks + getConfig().leaseGraceTicks, rules);
    int placed = lease == null ? 0 : lease.cells().size();
    if (placed == 0) {
      if (lease != null) {
        lease.release();
      }
      return Outcome.MISSED;
    }
    if (pays) {
      int kept = hand.amount() - placed;
      if (kept > 0) {
        hand.setAmount(kept);
        player.inventory().setMainHand(hand);
      } else {
        player.inventory().setMainHand(AdaptApi.platform().host().items().empty());
      }
      adjust(player, type, placed);
    }
    Loc base = lease.cells().get(0).location();
    AdaptApi.scheduler().runAt(base, () -> fold(owner, type, lease, pays, state), lifeTicks);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Id placeSound = FreeClimb.materialSound(lease.cells().get(0), "place");
    cue(base(cells, heading), new FxCue(ArchitectDeclarations.Cues.SLIDE_WALL, args(type, heading, use.level(), false, placeSound)),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(state), placed * 2, 0.6D)
            .sound(placeSound, 0.8F, 1.0F));
    return Outcome.QUIET;
  }

  private FxArgs args(Id type, Vec3 heading, int level, boolean crumble, Id sound) {
    return FxArgs.builder().id("block", type).vector("direction", heading)
        .integer("width", byLevel(getConfig().widthByLevel, level)).integer("height", byLevel(getConfig().heightByLevel, level))
        .flag("crumble", crumble).id("sound", sound).build();
  }

  /** The wall's cells, bottom row first, centred across the heading {@code behindBlocks} behind the player. */
  private List<BlockRef> cells(PlayerRef player, Vec3 heading, int level) {
    BlockRef feet = player.world().blockAt(player.location());
    int back = getConfig().behindBlocks;
    BlockRef middle = feet.relative((int) -heading.x() * back, 0, (int) -heading.z() * back);
    int width = byLevel(getConfig().widthByLevel, level);
    int height = byLevel(getConfig().heightByLevel, level);
    int sideX = (int) -heading.z();
    int sideZ = (int) heading.x();
    List<BlockRef> cells = new ArrayList<>(width * height);
    for (int up = 0; up < height; up++) {
      for (int across = -(width / 2); across <= width / 2; across++) {
        cells.add(middle.relative(sideX * across, up, sideZ * across));
      }
    }
    return cells;
  }

  /** Pushes a mob standing in {@code cell} out of the wall's far side; players are never moved and keep the cell open. */
  private void clear(PlayerRef player, BlockRef cell, Vec3 heading) {
    Box box = new Box(cell.x(), cell.y(), cell.z(), cell.x() + 1D, cell.y() + 1D, cell.z() + 1D);
    for (EntityRef entity : cell.world().entitiesIn(box.expand(1D), (EntityRef found) -> found instanceof LivingRef
        && !(found instanceof PlayerRef))) {
      if (!entity.boundingBox().overlaps(box) || !canDamageTarget(player, entity)) {
        continue;
      }
      Box body = entity.boundingBox();
      double half = Math.max(body.maxX() - body.minX(), body.maxZ() - body.minZ()) / 2D;
      double out = 0.5D + half + getConfig().pushClearance;
      Loc at = entity.location();
      double x = heading.x() == 0D ? at.x() : cell.x() + 0.5D - (heading.x() * out);
      double z = heading.z() == 0D ? at.z() : cell.z() + 0.5D - (heading.z() * out);
      entity.teleport(new Loc(at.world(), x, at.y(), z, at.yaw(), at.pitch()), TeleportCause.PLUGIN);
    }
  }

  /** Ends the wall at its time: the standing pieces crumble back into the owner's inventory. */
  private void fold(UUID owner, Id type, TemporaryTerrain.Lease lease, boolean pays, BlockStateRef state) {
    if (!lease.live()) {
      return;
    }
    List<BlockRef> standing = lease.cells();
    lease.release();
    PlayerRef player = AdaptApi.platform().host().player(owner);
    if (standing.isEmpty() || player == null || !player.isOnline()) {
      return;
    }
    Vec3 heading = heading(standing);
    Id breakSound = state.breakSound();
    cue(base(standing, heading), new FxCue(ArchitectDeclarations.Cues.SLIDE_WALL,
            args(type, heading, Math.max(1, getActiveLevel(player)), true, breakSound)),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(state), standing.size() * 2, 0.6D)
            .sound(breakSound, 0.6F, 1.0F));
    if (pays) {
      returned(owner, type, standing.get(0), standing.size());
    }
  }

  /** Hands {@code count} blocks of the wall back to the owner and takes them off the owed record. */
  private void returned(UUID owner, Id type, BlockRef at, int count) {
    PlayerRef player = AdaptApi.platform().host().player(owner);
    if (count <= 0 || player == null || !player.isOnline()) {
      return;
    }
    Erasing.giveBack(player, type, at, count);
    adjust(player, type, -count);
  }

  private void adjust(PlayerRef player, Id type, int change) {
    Map<Id, Integer> debts = read(owed.get(player));
    int left = debts.getOrDefault(type, 0) + change;
    if (left > 0) {
      debts.put(type, left);
    } else {
      debts.remove(type);
    }
    List<String> lines = new ArrayList<>(debts.size());
    for (Map.Entry<Id, Integer> debt : debts.entrySet()) {
      lines.add(debt.getKey() + "=" + debt.getValue());
    }
    owed.set(player, lines.isEmpty() ? null : lines);
  }

  private static Map<Id, Integer> read(List<String> lines) {
    Map<Id, Integer> debts = new HashMap<>();
    if (lines == null) {
      return debts;
    }
    for (String line : lines) {
      int split = line.lastIndexOf('=');
      Id type = split <= 0 ? null : Id.tryParse(line.substring(0, split));
      if (type != null) {
        try {
          debts.merge(type, Integer.parseInt(line.substring(split + 1)), Integer::sum);
        } catch (NumberFormatException ignored) {
          AdaptApi.log().verbose("Slide Wall skipped an unreadable owed line " + line);
        }
      }
    }
    return debts;
  }

  /** The middle of the wall's bottom edge. */
  private static Loc base(List<BlockRef> cells, Vec3 heading) {
    double x = 0D;
    double z = 0D;
    double y = Double.MAX_VALUE;
    for (BlockRef cell : cells) {
      x += cell.x() + 0.5D;
      z += cell.z() + 0.5D;
      y = Math.min(y, cell.y());
    }
    return new Loc(cells.get(0).world(), x / cells.size(), y, z / cells.size());
  }

  /** The wall's facing, read back from the line its cells run along. */
  private static Vec3 heading(List<BlockRef> cells) {
    BlockRef first = cells.get(0);
    for (BlockRef cell : cells) {
      if (cell.x() != first.x()) {
        return new Vec3(0D, 0D, 1D);
      }
    }
    return new Vec3(1D, 0D, 0D);
  }

  private boolean sprinted(PlayerRef player) {
    Long at = lastSprint.get(player.uuid());
    return player.isSprinting() || (at != null && System.currentTimeMillis() - at <= getConfig().sprintGraceMillis);
  }

  private static int ticks(long millis) {
    return (int) Math.max(1L, millis / 50L);
  }

  @ConfigDescription("The slide input with blocks in hand raises a wall of them behind you that folds back into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wall width in blocks at levels 1, 2 and 3.", impact = "Higher values cover more of the path.")
    int[] widthByLevel = {3, 5, 5};
    @ConfigDoc(value = "Wall height in blocks at levels 1, 2 and 3.", impact = "Higher values stop jumping and taller mobs.")
    int[] heightByLevel = {2, 2, 3};
    @ConfigDoc(value = "How long the wall stands at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more cover time.")
    long[] lastsMillisByLevel = {6_000L, 9_000L, 12_000L};
    @ConfigDoc(value = "Blocks behind you the wall rises.", impact = "Higher values leave more room between you and the wall.")
    int behindBlocks = 2;
    @ConfigDoc(value = "Ticks after the slide input before the wall rises.", impact = "Higher values put the wall farther back along a fast slide.")
    int riseDelayTicks = 6;
    @ConfigDoc(value = "How long after a sprint ends the sneak still counts as the slide input, in milliseconds.", impact = "Higher values forgive a late sneak.")
    long sprintGraceMillis = 350L;
    @ConfigDoc(value = "Cells within this many blocks of another player stay open.", impact = "Higher values keep the wall farther from other players.")
    int playerGap = 1;
    @ConfigDoc(value = "Extra gap between a pushed mob and the wall's far face, in blocks.", impact = "Higher values push mobs farther out.")
    double pushClearance = 0.05D;
    @ConfigDoc(value = "Ticks the blocks stay held past the fold, so the fold always runs first.", impact = "Rarely needs changing.")
    int leaseGraceTicks = 20;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 5_000L};
    }
  }
}
