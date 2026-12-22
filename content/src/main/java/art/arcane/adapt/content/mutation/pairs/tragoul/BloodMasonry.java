package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.tragoul.BloodCost;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * TragOul leading Architect, second ability: sneak and swap hands holding a Mason's Template that holds a copy and the
 * copy rises at once where you look, built of blood instead of blocks. It cannot be broken, leaves room round other
 * players and their animals, and sinks top row first when its time is up.
 */
public final class BloodMasonry extends PairAbility<BloodMasonry.Config> {
  private final Map<UUID, BloodBuild.Standing> stands = playerState();
  private final BloodBuild build = new BloodBuild(this, "tragoul-blood-masonry", stands);
  private Subscription captureSkip = Subscription.NONE;

  public BloodMasonry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("red_nether_bricks"));
    requires(Skyhook.ID, CrimsonTide.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    build.start();
    captureSkip = Skyhook.ignoreCaptured(build::owns);
  }

  @Override
  public void unregister() {
    captureSkip.cancel();
    captureSkip = Subscription.NONE;
    build.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** The structure's whole standing time comes first: the cooldown counts from when it falls. */
  @Override
  public long cooldownMillis(int level) {
    return super.cooldownMillis(level) + (byLevel(getConfig().durationTicksByLevel, level) * 50L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, byLevel(c.cellsByLevel, level), 1);
    statLore(v, Format.duration(byLevel(c.durationTicksByLevel, level) * 50L, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking() || getActiveLevel(player) <= 0 || copy(player.inventory().mainHand()) == null
        || !readyToFire(player)) {
      return;
    }
    if (fire(player, null, player.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    build.guard(e);
  }

  /** Stamped doors, trapdoors and gates stay shut: they are a look, not a working block. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.action() == InteractAction.RIGHT_CLICK_BLOCK && e.hasBlock() && build.owns(e.clickedBlock())) {
      e.setUseBlock(UseResult.DENY);
    }
  }

  /** The template's copy with its turn and mirror, or null when the item is not a template holding one. */
  private static MasonsTemplate.@Nullable Data copy(@Nullable ItemRef held) {
    MasonsTemplate template = MasonsTemplate.find();
    if (template == null || held == null || !template.is(held)) {
      return null;
    }
    MasonsTemplate.Data data = template.read(held).orElse(null);
    return data != null && data.hasPattern() ? data : null;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Config c = getConfig();
    MasonsTemplate.Data data = copy(player.inventory().mainHand());
    BlockRef aim = player.targetBlock(c.range);
    if (data == null || aim == null || aim.isAir()) {
      return Outcome.MISSED;
    }
    List<ArchitectPattern.Placement> cells = cells(player, data, aim.relative(0, 1, 0), byLevel(c.cellsByLevel, use.level()));
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    double hearts = Math.max(c.minHearts, Math.ceil(cells.size() / (double) c.cellsPerHeart));
    if (!BloodCost.pay(player, hearts * 2D, c.floorHearts * 2D, false)) {
      return Outcome.MISSED;
    }
    List<BloodBuild.Row> rows = rows(cells);
    int stand = byLevel(c.durationTicksByLevel, use.level());
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, c.playerGap, true, true, null);
    build.raise(player, rows, rules, stand, c.sinkTicksPerRow);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Loc base = aim.relative(0, 1, 0).center();
    cue(player, base, cells, rows.size(), 0);
    AdaptApi.scheduler().runAt(base, () -> cue(player, base, cells, rows.size(), 1), stand);
    addStat(player, "tragoul.blood-masonry.structures", 1);
    return Outcome.QUIET;
  }

  /**
   * The copy's cells bottom layer first, at most {@code cap}: open spots in loaded chunks the player may build on,
   * clear of other players, animals and mounts, with the other half of every door and tall plant beside its lower half.
   */
  private List<ArchitectPattern.Placement> cells(PlayerRef player, MasonsTemplate.Data data, BlockRef anchor, int cap) {
    Config c = getConfig();
    List<ArchitectPattern.Placement> placements = data.pattern.placements(anchor, data.turns, data.mirror);
    List<Loc> clear = keepClear(player, anchor, data.pattern.width() + data.pattern.depth() + data.pattern.height());
    List<ArchitectPattern.Placement> cells = new ArrayList<>(Math.min(cap, placements.size()));
    for (ArchitectPattern.Placement placement : placements) {
      if (cells.size() >= cap) {
        break;
      }
      add(player, cells, placement, clear, c.playerGap);
      ArchitectPattern.Placement partner = ArchitectPattern.partner(placement);
      if (partner != null && cells.size() < cap) {
        add(player, cells, partner, clear, c.playerGap);
      }
    }
    return cells;
  }

  private void add(PlayerRef player, List<ArchitectPattern.Placement> cells, ArchitectPattern.Placement placement,
                   List<Loc> clear, int gap) {
    BlockRef cell = placement.block();
    WorldRef world = cell.world();
    if (!world.isChunkLoaded(cell.x() >> 4, cell.z() >> 4) || cell.y() < world.minHeight() || cell.y() >= world.maxHeight()
        || !(cell.isAir() || cell.isReplaceable()) || cell.isLiquid() || !canBlockPlace(player, cell.location())
        || nearAny(clear, cell, gap)) {
      return;
    }
    cells.add(placement);
  }

  /** Where other players and the creatures someone has a claim on stand within reach of the stamp. */
  private List<Loc> keepClear(PlayerRef player, BlockRef anchor, int reach) {
    List<Loc> clear = new ArrayList<>();
    Loc at = anchor.location();
    double span = reach + getConfig().playerGap + 2D;
    Box area = new Box(at.x() - span, at.y() - span, at.z() - span, at.x() + span, at.y() + span, at.z() + span);
    for (EntityRef entity : anchor.world().entitiesIn(area, (EntityRef found) -> found instanceof LivingRef)) {
      LivingRef living = (LivingRef) entity;
      if (!living.uuid().equals(player.uuid()) && (living instanceof PlayerRef || TargetRules.claimed(living))) {
        clear.add(living.location());
      }
    }
    return clear;
  }

  private static boolean nearAny(List<Loc> clear, BlockRef cell, int gap) {
    for (Loc at : clear) {
      if (Math.abs(at.blockX() - cell.x()) <= gap && Math.abs(at.blockZ() - cell.z()) <= gap
          && cell.y() >= at.blockY() - gap && cell.y() <= at.blockY() + 1 + gap) {
        return true;
      }
    }
    return false;
  }

  /** One row per layer, bottom first, each starting on the tick the build queue reaches it. */
  private List<BloodBuild.Row> rows(List<ArchitectPattern.Placement> cells) {
    int perTick = Math.max(1, getConfig().buildBlocksPerTick);
    Map<Integer, List<TemporaryTerrain.BlockChange>> layers = new TreeMap<>();
    for (ArchitectPattern.Placement placement : cells) {
      layers.computeIfAbsent(placement.block().y(), (Integer y) -> new ArrayList<>())
          .add(new TemporaryTerrain.BlockChange(placement.block(), placement.state()));
    }
    List<BloodBuild.Row> rows = new ArrayList<>(layers.size());
    int before = 0;
    for (List<TemporaryTerrain.BlockChange> layer : layers.values()) {
      rows.add(new BloodBuild.Row(layer, before / perTick));
      before += layer.size();
    }
    return rows;
  }

  private void cue(PlayerRef player, Loc base, List<ArchitectPattern.Placement> cells, int rows, int phase) {
    int minX = Integer.MAX_VALUE;
    int minZ = Integer.MAX_VALUE;
    int maxX = Integer.MIN_VALUE;
    int maxZ = Integer.MIN_VALUE;
    for (ArchitectPattern.Placement placement : cells) {
      minX = Math.min(minX, placement.block().x());
      minZ = Math.min(minZ, placement.block().z());
      maxX = Math.max(maxX, placement.block().x());
      maxZ = Math.max(maxZ, placement.block().z());
    }
    int sizeX = maxX - minX + 1;
    int sizeZ = maxZ - minZ + 1;
    Loc hand = FxAnchors.hand(player, Hand.MAIN_HAND);
    Loc middle = new Loc(base.world(), minX + (sizeX / 2D), base.y(), minZ + (sizeZ / 2D));
    FxArgs args = FxArgs.builder().integer("sizeX", sizeX).integer("sizeZ", sizeZ).integer("rows", rows)
        .integer("phase", phase).number("dx", hand.x() - middle.x()).number("dy", hand.y() - middle.y())
        .number("dz", hand.z() - middle.z()).build();
    TragoulCues.play(this, middle, TragOulDeclarations.CUE_BLOOD_MASONRY, args, FxPriority.GAMEPLAY, player,
        (FxEmitter fx) -> {
          if (phase == 0) {
            fx.dustBurst(SkillMaterial.TRAGOUL_BLOOD, 14, Math.max(sizeX, sizeZ) * 0.35D, 0.8F)
                .sound(Sounds.BLOCK_BONE_BLOCK_PLACE, 0.8F, 0.7F)
                .sound(Sounds.BLOCK_SCULK_CATALYST_BLOOM, 0.6F, 0.8F);
          } else {
            fx.burst(Particles.WHITE_ASH, 14, Math.max(sizeX, sizeZ) * 0.3D)
                .sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 0.8F, 0.8F);
          }
        });
  }

  @ConfigDescription("Sneak and swap hands holding a Mason's Template with a copy to raise that copy where you look, paid for in blood instead of blocks. It cannot be broken and sinks after a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most cells a structure holds at levels 1, 2 and 3.", impact = "Higher values raise bigger copies.")
    int[] cellsByLevel = {64, 128, 216};
    @ConfigDoc(value = "How long the structure stands at levels 1, 2 and 3, in ticks, before it sinks.", impact = "Higher values keep it longer.")
    int[] durationTicksByLevel = {600, 900, 1_200};
    @ConfigDoc(value = "Cells paid for by each heart of blood.", impact = "Higher values make big copies cheaper.")
    int cellsPerHeart = 24;
    @ConfigDoc(value = "Least hearts of blood a structure costs.", impact = "Higher values make small copies dearer.")
    double minHearts = 2D;
    @ConfigDoc(value = "Hearts of health the cost never takes you below.", impact = "Higher values stop it from being cast when low.")
    double floorHearts = 2D;
    @ConfigDoc(value = "How far you can aim the structure, in blocks.", impact = "Higher values raise it from further off.")
    double range = 24D;
    @ConfigDoc(value = "Blocks left open round other players, their tamed animals and their mounts.", impact = "Higher values leave wider room.")
    int playerGap = 2;
    @ConfigDoc(value = "Most cells laid in one tick.", impact = "Lower values spread the rise over more ticks.")
    int buildBlocksPerTick = 64;
    @ConfigDoc(value = "Ticks between one layer sinking and the next, top layer first.", impact = "Higher values make a gentler sink.")
    int sinkTicksPerRow = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
