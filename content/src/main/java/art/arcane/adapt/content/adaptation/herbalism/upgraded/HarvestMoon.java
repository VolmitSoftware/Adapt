package art.arcane.adapt.content.adaptation.herbalism.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismField;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismLuck;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismLuckyDrops;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismReplant;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismScarecrows;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Harvest &amp; Replant, Compost Cascade and Herbalist's Luck fused: right-clicking a mature crop with a hoe sweeps the
 * whole field around it, harvesting and replanting every mature crop. Crops that grew on their own pay skill XP and
 * may drop a lucky extra; crops grown with bone meal or by Adapt pay neither. Sneak-clicking a composter runs Compost
 * Cascade, and the Scarecrow tool tends a square of the field while its owner is near.
 */
public class HarvestMoon extends SkillUpgrade<HarvestMoon.Config> {
  public static final Id ID = Id.adapt("herbalism/upgrade/harvest_moon");

  private static final Rgb HARVEST = new Rgb(230, 190, 70);
  private static final int WAVE_STEPS = 12;
  private static final int WAVE_STAGE_TICKS = 3;
  private final HerbalismHarvest harvest = new HerbalismHarvest(this, HerbalismReplant.MATERIALS,
      (BlockRef crop) -> crop != null && !Mutations.farmedHarvest(crop), (PlayerRef p, boolean replanted) -> {
        if (replanted) {
          addStat(p, "harvest.planted", 1);
        }
        addStat(p, "harvest.blocks", 1);
        addStat(p, "herbalism.harvest-moon.crops-harvested", 1);
      });
  private final HerbalismLuckyDrops luck = new HerbalismLuckyDrops(this, (PlayerRef p) -> {
    addStat(p, "herbalism.harvest-moon.bonus-yields", 1);
  });

  private static final List<BiConsumer<PlayerRef, List<Pick>>> SWEEP_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<FieldHook> FIELD_HOOKS = new CopyOnWriteArrayList<>();
  private static final Map<Id, BiConsumer<PlayerRef, BlockRef>> HARVEST_LISTENERS = new ConcurrentHashMap<>();

  private final Cooldowns gestures = cooldowns();
  private final Scarecrow scarecrow;
  private final HerbalismScarecrows scarecrows;

  public HarvestMoon() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("golden_hoe"));
    setInterval(2000);
    scarecrow = registerTool(new Scarecrow(this));
    scarecrows = new HerbalismScarecrows(this, HerbalismReplant.MATERIALS, this::scarecrowSettings, scarecrow::worn,
        (PlayerRef p, int harvested) -> {
          addStat(p, "harvest.blocks", harvested);
          addStat(p, "herbalism.harvest-moon.scarecrow-harvests", harvested);
        });
  }

  public HerbalismScarecrows scarecrows() {
    return scarecrows;
  }

  /** Runs after every Harvest Moon sweep with the player and the crops it picked; echoes are not reported. */
  public static Subscription onSweep(BiConsumer<PlayerRef, List<Pick>> listener) {
    SWEEP_LISTENERS.add(listener);
    return () -> SWEEP_LISTENERS.remove(listener);
  }

  /** Runs after a sweep's field scan and before its ripe crops are collected; crops a hook ripens join the sweep. */
  public static Subscription beforeSweep(FieldHook hook) {
    FIELD_HOOKS.add(hook);
    return () -> FIELD_HOOKS.remove(hook);
  }

  /** Runs on each ripe crop a sweep harvested; a second listener under {@code key} replaces the first. */
  public static Subscription onHarvest(Id key, BiConsumer<PlayerRef, BlockRef> listener) {
    HARVEST_LISTENERS.put(key, listener);
    return () -> HARVEST_LISTENERS.remove(key, listener);
  }

  /** Whether the shared gesture cooldown of Harvest Moon has run out for the player. */
  public boolean gestureReady(PlayerRef player) {
    return gestures.isReady(player.uuid(), getConfig().cooldownTicks * 50L);
  }

  /** Starts the shared gesture cooldown, putting any hoe in either hand on cooldown with it. */
  public void markGesture(PlayerRef player) {
    gestures.mark(player.uuid());
    for (ItemRef held : List.of(player.inventory().mainHand(), player.inventory().offHand())) {
      if (ItemKinds.isTool(held) && ItemKinds.isHoe(held)) {
        player.setCooldown(held.type(), getConfig().cooldownTicks);
      }
    }
  }

  /**
   * Sweeps the field around {@code center} out to {@code radius} as the player, with Harvest Moon's replant, luck and XP
   * rules and protection per crop, handing produce to the player as a sweep does. {@code echo} skips every hook and
   * listener, so an echo cannot echo.
   */
  public void sweep(PlayerRef player, BlockRef center, double radius, boolean echo) {
    if (!sweepable(player, center, radius)) {
      return;
    }
    List<SweepHook> hooks = echo ? List.of() : hooks(SweepHook.class);
    boolean taking = false;
    for (SweepHook hook : hooks) {
      taking |= hook.takesProduce(player);
    }
    boolean farmed = Mutations.farmedHarvest(center);
    List<ItemRef> produce = new ArrayList<>();
    List<Pick> picks = collect(player, center, radius, player.inventory().mainHand().copy(),
        getBonusChance(getActiveLevel(player)), taking ? produce::addAll : null, echo);
    if (picks.isEmpty()) {
      return;
    }
    harvest.release(player, center, echo ? produce : runHooks(player, center, farmed, picks, produce, hooks));
    xpOnHarvests(player, crops(picks), getConfig().xpPerCrop);
  }

  /**
   * As an echo {@link #sweep}, with every produce stack handed to {@code sink} instead of the player; the crops
   * harvested.
   */
  public int reap(PlayerRef player, BlockRef center, double radius, Consumer<ItemRef> sink) {
    if (!sweepable(player, center, radius)) {
      return 0;
    }
    List<Pick> picks = collect(player, center, radius, player.inventory().mainHand().copy(),
        getBonusChance(getActiveLevel(player)), (List<ItemRef> items) -> {
          for (ItemRef item : items) {
            sink.accept(item);
          }
        }, true);
    xpOnHarvests(player, crops(picks), getConfig().xpPerCrop);
    return picks.size();
  }

  private boolean sweepable(PlayerRef player, BlockRef center, double radius) {
    return getActiveLevel(player) > 0 && radius > 0D
        && (!AdaptApi.scheduler().isRegionized() || AdaptApi.scheduler().ownsArea(center.location(), radius, radius));
  }

  /** Runs the field hooks, then harvests every ripe crop in the field into {@code picks}, which it returns. */
  private List<Pick> collect(PlayerRef p, BlockRef target, double radius, ItemRef tool, double bonusChance,
                             @Nullable Consumer<List<ItemRef>> sink, boolean echo) {
    if (!echo) {
      runFieldHooks(p, target, radius);
    }
    List<Pick> picks = new ArrayList<>();
    HerbalismField.scan(target.world(), target.location(), radius, getConfig().fieldBlockBudget, (BlockRef crop) -> {
      if (HerbalismHarvest.isMature(crop)) {
        pick(p, crop, tool, bonusChance, sink, picks, echo);
      }
    });
    return picks;
  }

  /** Hands the field's unripe crops, nearest first, to every field hook; skipped while none is registered. */
  private void runFieldHooks(PlayerRef p, BlockRef target, double radius) {
    if (FIELD_HOOKS.isEmpty()) {
      return;
    }
    List<BlockRef> unripe = new ArrayList<>();
    HerbalismField.scan(target.world(), target.location(), radius, getConfig().fieldBlockBudget, (BlockRef crop) -> {
      BlockStateRef state = crop.state();
      if (state.age() >= 0 && state.age() < state.maxAge() && HerbalismGrowables.ageIsRipeness(crop.type())) {
        unripe.add(crop);
      }
    });
    unripe.sort(Comparator.comparingDouble((BlockRef crop) -> crop.center().distanceSquared(target.center())));
    List<BlockRef> field = List.copyOf(unripe);
    for (FieldHook hook : FIELD_HOOKS) {
      hook.field(p, target, field);
    }
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef p = learner.player();
      if (p != null) {
        withPlayerThread(p, () -> scarecrows.tend(p, getActiveLevel(p)));
      }
    }
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, HerbalismReplant.MATERIALS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getFieldRadius(level), 0), 1);
    statLore(v, Format.f(getBonusChance(level), 0) + "%", 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getConfig().cooldownTicks * 50D, 1), 3);
    statLore(v, getScarecrows(level), 4);
    int side = (getScarecrowHalf(level) * 2) + 1;
    statLore(v, side + "x" + side, 5);
    grantedLore(v, level);
  }

  @Handle(priority = EventPriority.HIGH)
  public void onRepair(PlayerInteractEvent e) {
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND) {
      return;
    }
    PlayerRef p = e.player();
    int level = getActiveLevel(p);
    if (level > 0 && scarecrows.repair(p, level, e.clickedBlock(), e.item())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    scarecrows.broken(e.block(), () -> e.setDropItems(false));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBurnEvent e) {
    if (scarecrows.guards(e.block())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    e.blocks().removeIf(scarecrows::guards);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    e.blocks().removeIf(scarecrows::guards);
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(BlockPistonEvent e) {
    for (BlockRef block : e.blocks()) {
      if (scarecrows.guards(block)) {
        e.setCancelled(true);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityChangeBlockEvent e) {
    if (scarecrows.keepsFarmland(e.entity(), e.block())) {
      e.setCancelled(true);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    scarecrows.forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND
        || e.useBlock() == UseResult.DENY) {
      return;
    }

    PlayerRef p = e.player();
    BlockRef target = e.clickedBlock();
    int level = getActiveLevel(p);
    if (level <= 0 || target == null || !HerbalismHarvest.isMature(target) || !canBlockBreak(p, target.location())) {
      return;
    }

    HerbalismHarvest.Hoe hoe = HerbalismHarvest.readyHoe(this, p);
    double radius = getFieldRadius(level);
    if (hoe == null
        || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().ownsArea(target.location(), radius, radius))) {
      return;
    }

    double bonusChance = getBonusChance(level);
    List<SweepHook> hooks = hooks(SweepHook.class);
    boolean taking = false;
    for (SweepHook hook : hooks) {
      taking |= hook.takesProduce(p);
    }
    boolean targetFarmed = Mutations.farmedHarvest(target);
    if (!taking && ExcavationFidelity.waves() && sweepAsWave(p, target, targetFarmed, hoe, radius, bonusChance, hooks)) {
      markGesture(p);
      p.setCooldown(hoe.material(), getConfig().cooldownTicks);
      HudStatus.cooldown(p, this, getConfig().cooldownTicks * 50L);
      cue(p, MutationCue.WORK);
      sweepFx(p, target, radius, 0);
      return;
    }
    List<ItemRef> produce = new ArrayList<>();
    Consumer<List<ItemRef>> sink = taking ? produce::addAll : null;
    List<Pick> picks = collect(p, target, radius, hoe.tool(), bonusChance, sink, false);
    if (picks.isEmpty()) {
      return;
    }
    markGesture(p);
    harvest.release(p, target, runHooks(p, target, targetFarmed, picks, produce, hooks));
    List<BlockRef> harvested = crops(picks);

    if (hoe.offHand()) {
      damageOffHand(p, harvested.size());
    } else {
      damageHand(p, harvested.size());
    }
    p.setCooldown(hoe.material(), getConfig().cooldownTicks);
    HudStatus.cooldown(p, this, getConfig().cooldownTicks * 50L);
    xpOnHarvests(p, harvested, getConfig().xpPerCrop);
    cue(p, MutationCue.WORK);
    sweepFx(p, target, radius, harvested.size());
  }

  private void sweepFx(PlayerRef p, BlockRef target, double radius, int crops) {
    HerbalismFidelity.cue(this, target.center(), "harvest_sweep", FxArgs.builder().number("radius", radius)
            .integer("crops", crops).build(), FxPriority.TRANSITION, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> {
          Looks.waveRig(this, target.center().add(0, -0.5D, 0), 0.5D, radius, 12, HARVEST, FxKind.AESTHETIC, p);
          fx.sound(Sounds.ITEM_SHOVEL_FLATTEN, 0.8F, 0.8F);
        });
  }

  /**
   * Where clients draw staged breaking, the sweep harvests outward from the clicked crop in rings, each crop's produce
   * reaching the player as it is picked; false, with nothing harvested, when there is nothing to sweep.
   */
  private boolean sweepAsWave(PlayerRef p, BlockRef target, boolean targetFarmed, HerbalismHarvest.Hoe hoe, double radius,
                              double bonusChance, List<SweepHook> hooks) {
    runFieldHooks(p, target, radius);
    List<BlockRef> ripe = new ArrayList<>();
    HerbalismField.scan(target.world(), target.location(), radius, getConfig().fieldBlockBudget, (BlockRef crop) -> {
      if (HerbalismHarvest.isMature(crop)) {
        ripe.add(crop);
      }
    });
    if (ripe.isEmpty()) {
      return false;
    }
    ripe.sort(Comparator.comparingDouble((BlockRef crop) -> crop.center().distanceSquared(target.center())));
    List<Pick> picks = new ArrayList<>();
    return ExcavationFidelity.breakWave(p, ripe, Math.max(1, ripe.size() / WAVE_STEPS), WAVE_STAGE_TICKS,
        (BlockRef crop) -> {
          if (HerbalismHarvest.isMature(crop)) {
            pick(p, crop, hoe.tool(), bonusChance, (List<ItemRef> produce) -> deliver(p, crop, produce), picks, false);
          }
        }, () -> {
          if (picks.isEmpty() || !p.isOnline()) {
            return;
          }
          harvest.release(p, target, runHooks(p, target, targetFarmed, picks, new ArrayList<>(), hooks));
          List<BlockRef> harvested = crops(picks);
          if (hoe.offHand()) {
            damageOffHand(p, harvested.size());
          } else {
            damageHand(p, harvested.size());
          }
          xpOnHarvests(p, harvested, getConfig().xpPerCrop);
        });
  }

  /**
   * Harvests the mature {@code crop}, rolling luck when it was not farmed, and records it in {@code picks}; harvest
   * listeners hear of it unless {@code echo}.
   */
  private void pick(PlayerRef p, BlockRef crop, ItemRef tool, double bonusChance,
                    @Nullable Consumer<List<ItemRef>> sink, List<Pick> picks, boolean echo) {
    Id type = crop.type();
    boolean farmed = Mutations.farmedHarvest(crop);
    if (!harvest.harvest(p, crop, tool, sink)) {
      return;
    }
    if (!echo) {
      for (BiConsumer<PlayerRef, BlockRef> listener : HARVEST_LISTENERS.values()) {
        listener.accept(p, crop);
      }
    }
    picks.add(new Pick(crop, type, farmed, type.equals(crop.type()) && crop.state().age() == 0));
    if (!farmed) {
      luck.roll(p, crop, bonusChance, HerbalismLuck.LUCK_FOOD);
    }
  }

  /**
   * Hands a finished sweep to every sweep hook, then every pick hook, once each; returns the produce the sweep hooks
   * leave of {@code produce}.
   */
  private List<ItemRef> runHooks(PlayerRef p, BlockRef target, boolean targetFarmed, List<Pick> picks,
                                 List<ItemRef> produce, List<SweepHook> hooks) {
    List<ItemRef> left = produce;
    for (SweepHook hook : hooks) {
      left = hook.swept(p, target, targetFarmed, left);
    }
    List<Pick> picked = List.copyOf(picks);
    for (PickHook hook : hooks(PickHook.class)) {
      hook.picked(p, target, targetFarmed, picked);
    }
    for (BiConsumer<PlayerRef, List<Pick>> listener : SWEEP_LISTENERS) {
      listener.accept(p, picked);
    }
    return left;
  }

  private static List<BlockRef> crops(List<Pick> picks) {
    List<BlockRef> crops = new ArrayList<>(picks.size());
    for (Pick pick : picks) {
      crops.add(pick.crop());
    }
    return crops;
  }

  /** Each picked crop's produce flies from the crop to the player as it is picked and lands in the inventory. */
  private static void deliver(PlayerRef p, BlockRef crop, List<ItemRef> produce) {
    for (ItemRef item : produce) {
      if (item == null || item.isEmpty()) {
        continue;
      }
      ExcavationFidelity.flyIn(item.copy(), crop.center(), p, null);
      List<ItemRef> leftovers = p.inventory().addItem(item);
      if (leftovers != null) {
        for (ItemRef leftover : leftovers) {
          p.world().dropItem(p.location().position(), leftover);
        }
      }
    }
  }

  /** The signatures of the pairs built so far that take part in sweeps as {@code kind}; few, so a sweep finds them each time. */
  private static <T> List<T> hooks(Class<T> kind) {
    List<T> hooks = new ArrayList<>(1);
    for (Signature<?> signature : AdaptApi.content().signatures()) {
      if (kind.isInstance(signature)) {
        hooks.add(kind.cast(signature));
      }
    }
    return hooks;
  }

  /** A signature that takes part in its player's Harvest Moon sweeps. */
  public interface SweepHook {
    /** Whether it takes the produce of this player's sweep; asked before every sweep, so it stays cheap. */
    boolean takesProduce(PlayerRef p);

    /**
     * A sweep around {@code target} harvested at least one crop; {@code farmed} when the clicked crop was. {@code produce}
     * holds what the sweep yielded, without the seeds kept for replanting, when a hook takes produce, else nothing.
     * Returns what it leaves, which reaches the player as the sweep's produce would.
     */
    List<ItemRef> swept(PlayerRef p, BlockRef target, boolean farmed, List<ItemRef> produce);
  }

  /**
   * A crop a sweep harvested: {@code type} as it was, {@code farmed} when it was before the harvest, {@code replanted}
   * when it grew back from seed.
   */
  public record Pick(BlockRef crop, Id type, boolean farmed, boolean replanted) {
  }

  /** A signature that acts on the crops its player's Harvest Moon sweeps pick, once the sweep has finished. */
  public interface PickHook {
    /**
     * A sweep around {@code target} finished, having harvested {@code picks}, at least one, in the order it took them;
     * {@code farmed} when the clicked crop was.
     */
    void picked(PlayerRef p, BlockRef target, boolean farmed, List<Pick> picks);
  }

  /** Called after the field scan with the field's unripe crops, nearest first. */
  @FunctionalInterface
  public interface FieldHook {
    void field(PlayerRef player, BlockRef target, List<BlockRef> unripe);
  }

  public double getFieldRadius(int level) {
    return getConfig().fieldRadiusBase + (level * getConfig().fieldRadiusPerLevel);
  }

  HerbalismScarecrows.Settings scarecrowSettings(int level) {
    return new HerbalismScarecrows.Settings(getScarecrows(level), getScarecrowHalf(level),
        getConfig().scarecrowWearLimit, getConfig().scarecrowHarvestsPerPass, getConfig().scarecrowRepairPerHay,
        getConfig().scarecrowRange);
  }

  int getScarecrows(int level) {
    return Math.max(1, getConfig().scarecrowsPerLevel * level);
  }

  int getScarecrowHalf(int level) {
    return Math.max(1, getConfig().scarecrowHalfBase + (level * getConfig().scarecrowHalfPerLevel));
  }

  double getBonusChance(int level) {
    return Math.min(100D, getConfig().bonusChanceBase + (level * getConfig().bonusChancePerLevel));
  }

  @ConfigDescription("Right-click a mature crop with a hoe to harvest and replant the whole field, with a chance of extra produce.")
  public static class Config extends SkillUpgrade.ToolConfig {
    @ConfigDoc(value = "Field radius before level scaling, in blocks.", impact = "Higher values sweep larger fields.")
    double fieldRadiusBase = 4;
    @ConfigDoc(value = "Field radius added per level, in blocks.", impact = "Higher values widen the sweep at higher levels.")
    double fieldRadiusPerLevel = 2;
    @ConfigDoc(value = "Most blocks one sweep inspects.", impact = "Lower values reduce work on huge fields.")
    int fieldBlockBudget = 8192;
    @ConfigDoc(value = "Bonus drop chance per crop before level scaling, in percent.", impact = "Higher values make extra produce more common.")
    double bonusChanceBase = 5;
    @ConfigDoc(value = "Bonus drop chance per crop added per level, in percent.", impact = "Higher values reward higher levels more.")
    double bonusChancePerLevel = 5;
    @ConfigDoc(value = "Hoe cooldown after a sweep, in ticks.", impact = "Lower values allow sweeping more often.")
    int cooldownTicks = 60;
    @ConfigDoc(value = "Skill XP for each crop the sweep harvests.", impact = "Higher values reward large fields.")
    double xpPerCrop = 1;
    @ConfigDoc(value = "Scarecrows a player may stand per level.", impact = "Higher values let one player tend more fields.")
    int scarecrowsPerLevel = 1;
    @ConfigDoc(value = "Distance from a scarecrow to the edge of its square before level scaling, in blocks.", impact = "Higher values give every scarecrow a larger square.")
    int scarecrowHalfBase = 2;
    @ConfigDoc(value = "Distance added to a scarecrow's square per level, in blocks.", impact = "Higher values widen the square at higher levels.")
    int scarecrowHalfPerLevel = 2;
    @ConfigDoc(value = "Harvests a scarecrow makes before it wears out.", impact = "Lower values make scarecrows need hay sooner.")
    int scarecrowWearLimit = 2000;
    @ConfigDoc(value = "Harvests one hay bale gives back to a worn scarecrow.", impact = "Higher values make repairs cheaper.")
    int scarecrowRepairPerHay = 250;
    @ConfigDoc(value = "Most crops one scarecrow harvests per pass, every two seconds.", impact = "Higher values clear ripe fields faster.")
    int scarecrowHarvestsPerPass = 8;
    @ConfigDoc(value = "How near the owner must be for a scarecrow to work, in blocks.", impact = "Higher values keep distant fields tended.")
    double scarecrowRange = 64;
  }
}
