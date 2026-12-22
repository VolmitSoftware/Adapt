package art.arcane.adapt.content.mutation.pairs.nether;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockChange;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Nether leading Architect, third ability: a chalk fill run on a finished box guide drawn over lava cools every lava
 * source at the surface inside the box into stone, laid a few blocks a tick in a sweep from the first corner. An empty
 * off hand lays basalt; a held basalt or blackstone block picks that stone and is not spent. The fill joins Wrecking
 * Hand's undo, which turns it back to lava.
 */
public final class CoolingField extends PairAbility<CoolingField.Config> {
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id BASALT = Id.minecraft("basalt");
  private static final Id EXTINGUISH = Id.minecraft("block.lava.extinguish");
  /** Blocks above and below the guide's corners searched for the lava surface. */
  private static final int SURFACE_REACH = 3;
  private static final int COOL_TICKS = 16;
  private final Map<UUID, Fill> fills = playerState();
  private Subscription fillHook = Subscription.NONE;

  public CoolingField(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("basalt"));
    requires(ArchitectChalkLine.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    fillHook.cancel();
    fillHook = ArchitectChalkLine.onFill(this::intercept);
  }

  @Override
  public void unregister() {
    fillHook.cancel();
    fillHook = Subscription.NONE;
    for (Fill fill : List.copyOf(fills.values())) {
      fill.finish();
    }
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int side = byLevel(getConfig().maxSideByLevel, level);
    statLore(v, side + "x" + side, 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /**
   * An empty off hand never reaches Master Builder's fill, so the fill click is read here, before Wrecking Hand
   * would take the same click as an undo.
   */
  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef off = player.inventory().offHand();
    if (!NetherChalk.fillClick(e) || (off != null && !off.isEmpty())) {
      return;
    }
    WandData wand = ChalkWandItem.read(player.inventory().mainHand());
    if (wand == null || !overLava(player, wand) || !NetherChalk.masterBuilder(player)) {
      return;
    }
    e.setUseItem(UseResult.DENY);
    e.setUseBlock(UseResult.DENY);
    e.setCancelled(true);
    start(player, wand, BASALT);
  }

  /** A basalt or blackstone block in the off hand reaches Master Builder's fill; a box over lava is taken here. */
  private boolean intercept(PlayerRef player, WandData wand, @Nullable ItemRef offHand) {
    if (offHand == null || offHand.isEmpty() || !getConfig().allowedBlocks.contains(offHand.type().toString())
        || !overLava(player, wand)) {
      return false;
    }
    start(player, wand, offHand.type());
    return true;
  }

  private boolean overLava(PlayerRef player, WandData wand) {
    int level = getActiveLevel(player);
    return level > 0 && !lava(player.world(), wand, byLevel(getConfig().maxSideByLevel, level)).isEmpty();
  }

  private void start(PlayerRef player, WandData wand, Id stone) {
    Fill running = fills.get(player.uuid());
    if (running == null) {
      fire(player, null, player.location(), false, new Request(wand, stone));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Request request = context(Request.class);
    BlockStateRef stone = request == null ? null : AdaptApi.platform().host().items().blockState(request.stone());
    if (stone == null) {
      return Outcome.MISSED;
    }
    List<BlockRef> cells = lava(player.world(), request.wand(), byLevel(getConfig().maxSideByLevel, use.level()));
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    Fill fill = new Fill(player, cells, stone);
    fills.put(player.uuid(), fill);
    fill.task = AdaptApi.scheduler().repeatAt(cells.getFirst().location(), fill::tick, 1L, 1L);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /**
   * The lava sources at the surface of each column inside the finished box guide, clipped to {@code maxSide} from its
   * first corner, in a sweep from that corner. Flowing lava is left out.
   */
  static List<BlockRef> lava(WorldRef world, WandData wand, int maxSide) {
    if (wand.mode() != Mode.CUBE || wand.plan().points().size() != 2 || !world.uid().equals(wand.plan().worldId())) {
      return List.of();
    }
    Point a = wand.plan().points().getFirst();
    Point b = wand.plan().points().get(1);
    int side = Math.max(1, maxSide) - 1;
    int stepX = b.x() >= a.x() ? 1 : -1;
    int stepZ = b.z() >= a.z() ? 1 : -1;
    int endX = a.x() + (stepX * Math.min(Math.abs(b.x() - a.x()), side));
    int endZ = a.z() + (stepZ * Math.min(Math.abs(b.z() - a.z()), side));
    int top = Math.max(a.y(), b.y()) + SURFACE_REACH;
    int bottom = Math.min(a.y(), b.y()) - SURFACE_REACH;
    List<BlockRef> cells = new ArrayList<>();
    for (int x = a.x(); x != endX + stepX; x += stepX) {
      for (int z = a.z(); z != endZ + stepZ; z += stepZ) {
        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
          continue;
        }
        BlockRef surface = surface(world, x, z, top, bottom);
        if (surface != null && source(surface)) {
          cells.add(surface);
        }
      }
    }
    cells.sort(Comparator.comparingInt((BlockRef cell) -> Math.abs(cell.x() - a.x()) + Math.abs(cell.z() - a.z())));
    return cells;
  }

  private static @Nullable BlockRef surface(WorldRef world, int x, int z, int top, int bottom) {
    for (int y = top; y >= bottom; y--) {
      BlockRef block = world.blockAt(x, y, z);
      if (!block.isAir()) {
        return LAVA.equals(block.type()) ? block : null;
      }
    }
    return null;
  }

  private static boolean source(BlockRef block) {
    String level = block.state().property("level");
    return LAVA.equals(block.type()) && (level == null || "0".equals(level));
  }

  private record Request(WandData wand, Id stone) {
  }

  /** One fill running a few blocks a tick; its changes join Wrecking Hand's undo when it ends. */
  private final class Fill {
    private final PlayerRef player;
    private final List<BlockRef> cells;
    private final BlockStateRef stone;
    private final List<BlockChange> cooled = new ArrayList<>();
    private int next;
    private int ticks;
    private volatile @Nullable TaskHandle task;

    private Fill(PlayerRef player, List<BlockRef> cells, BlockStateRef stone) {
      this.player = player;
      this.cells = cells;
      this.stone = stone;
    }

    private void tick() {
      if (!player.isOnline()) {
        finish();
        return;
      }
      int laid = 0;
      BlockRef front = null;
      while (laid < Math.max(1, getConfig().blocksPerTick) && next < cells.size()) {
        BlockRef cell = cells.get(next++);
        if (!source(cell) || !canBlockPlace(player, cell.location())
            || !ProtectionProbes.attemptBlockPlaceProbe(player, cell)) {
          continue;
        }
        BlockStateRef lava = cell.state();
        cell.setState(stone, true);
        XpProvenance.recordPlacement(cell, player);
        cooled.add(new BlockChange(cell, lava));
        front = cell;
        laid++;
      }
      if (front != null && ticks++ % Math.max(1, getConfig().cueEveryTicks) == 0) {
        int count = laid;
        BlockRef shown = front;
        cue(shown.center(), new FxCue(NetherDeclarations.Cues.COOLING_FIELD, FxArgs.builder()
                .integer("laid", count).id("block", stone.type()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
            (FxEmitter fx) -> {
              fx.particle(Particles.LARGE_SMOKE, Math.min(6, count), 0D, 0.6D, 0D, 0.6D, 0.02D)
                  .particle(Particles.LAVA, 1, 0D, 0.5D, 0D, 0.4D, 0D)
                  .sound(EXTINGUISH, 0.35F, 1.1F);
              NetherChalk.packGlow(CoolingField.this, shown.center(), player, PackLook.FLAME,
                  SkillMaterial.NETHER_EMBER, 1.05D, COOL_TICKS);
            });
      }
      if (next >= cells.size()) {
        finish();
      }
    }

    private void finish() {
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
      if (!fills.remove(player.uuid(), this)) {
        return;
      }
      WreckingHand hand = WreckingHand.find();
      if (hand != null && !cooled.isEmpty()) {
        hand.recordUndo(player, List.copyOf(cooled), MasterBuilder.ID);
      }
    }
  }

  @ConfigDescription("A chalk fill on a box guide over lava cools the lava inside into basalt or the stone you hold.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest side of the box one fill cools, in blocks, at levels 1, 2 and 3.", impact = "Higher values cool wider lava lakes at once.")
    int[] maxSideByLevel = {16, 24, 32};
    @ConfigDoc(value = "Block ids an off-hand block may pick to lay instead of basalt.", impact = "Adding blocks lets fills lay them; keep to plain stone.")
    List<String> allowedBlocks = new ArrayList<>(List.of("minecraft:basalt", "minecraft:smooth_basalt",
        "minecraft:polished_basalt", "minecraft:blackstone", "minecraft:polished_blackstone",
        "minecraft:polished_blackstone_bricks"));
    @ConfigDoc(value = "Lava blocks cooled per tick.", impact = "Higher values finish sooner but cost more per tick.")
    int blocksPerTick = 16;
    @ConfigDoc(value = "Ticks between the cooling cues of one fill.", impact = "Lower values draw the front more often at some cost.")
    int cueEveryTicks = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{60000L, 45000L, 30000L};
    }
  }
}
