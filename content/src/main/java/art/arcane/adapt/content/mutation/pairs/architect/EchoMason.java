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
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectDemolition;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewind;
import art.arcane.adapt.content.adaptation.chronos.ChronosTemporalEcho;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.content.skill.ChronosDeclarations;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Chronos, second ability: sneak and swap hands with a clock to record your placements; sneak-swap
 * at a block to have your time echo build the recording again there, in your order, turned to your facing and mirrored
 * when you look straight down. Every replayed block is paid from your supplies; stored Time in a Bottle seconds only buy
 * speed. At the top level a replay aimed at a chalk guide repeats along it. Mason's Eraser on a replayed block takes the
 * whole replay back and refunds it.
 */
public final class EchoMason extends PairAbility<EchoMason.Config> {
  private static final Id CLOCK = Id.minecraft("clock");
  private final MutationStore.PlayerSlot<List<String>> saved;
  private final Map<UUID, MasonRecording> recording = new ConcurrentHashMap<>();
  private final Set<UUID> replaying = ConcurrentHashMap.newKeySet();
  private final Map<UUID, List<MasonReplay>> replays = new ConcurrentHashMap<>();
  private Subscription press = Subscription.NONE;

  public EchoMason(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
    saved = MutationStore.player(this, "recording", DataCodecs.STRING_LIST, MasonRecording.MAX_BYTES);
  }

  @Override
  protected void onRuntimeActivated() {
    press = ChronosRewind.PRESSES.takeover(this, this::pressed);
  }

  @Override
  public void unregister() {
    press.cancel();
    recording.clear();
    replaying.clear();
    replays.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().placementsByLevel, level), 1);
    statLore(v, Format.f(getConfig().replayPaceMultiplier, 0), 2);
    statLore(v, getConfig().blocksPerStoredSecond, 3);
    statLore(v, onOff(level >= getConfig().repeatAlongGuideLevel), 4);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    if (BindingRoute.vanilla(e.player(), ChronosDeclarations.TRIGGER) && pressed(e.player())) {
      e.setCancelled(true);
    }
  }

  private boolean pressed(PlayerRef player) {
    if (!player.isSneaking() || getActiveLevel(player) <= 0
        || !(CLOCK.equals(player.inventory().mainHand().type()) || CLOCK.equals(player.inventory().offHand().type()))) {
      return false;
    }
    fire(player, null, player.location(), false);
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    MasonRecording running = recording.remove(player.uuid());
    if (running != null) {
      return stop(player, running);
    }
    List<BlockRef> sight = player.lastTwoTargetBlocks(getConfig().aimReach);
    BlockRef target = sight.isEmpty() ? null : sight.getLast();
    MasonRecording stored = MasonRecording.decode(saved.get(player));
    if (target == null || target.isAir() || stored == null || stored.isEmpty()) {
      recording.put(player.uuid(), MasonRecording.start(player, AdaptApi.clock().millis()));
      markCue(player, player.location(), "start");
      HudStatus.show(player, this, line("recording"));
      return Outcome.QUIET;
    }
    if (replaying.contains(player.uuid()) || BuildBatches.isRunning(player)) {
      return Outcome.MISSED;
    }
    BlockRef anchor = sight.size() > 1 && (sight.getFirst().isAir() || sight.getFirst().isReplaceable())
        ? sight.getFirst() : target.relative(0, 1, 0);
    return replay(player, stored, anchor, target, use.level()) ? Outcome.QUIET : Outcome.MISSED;
  }

  private Outcome stop(PlayerRef player, MasonRecording running) {
    markCue(player, player.location(), "stop");
    if (running.isEmpty()) {
      HudStatus.show(player, this, line("empty"));
      return Outcome.QUIET;
    }
    saved.set(player, running.encode());
    HudStatus.show(player, this, line("saved").with("count", running.size()));
    return Outcome.QUIET;
  }

  /** Hand placements while recording, in order, up to the level's cap; replays and other batches never record. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    MasonRecording running = recording.get(player.uuid());
    if (running == null || e.isCancelled() || replaying.contains(player.uuid()) || BuildBatches.isRunning(player)) {
      return;
    }
    int cap = byLevel(getConfig().placementsByLevel, Math.max(1, getActiveLevel(player)));
    if (running.add(e.block(), AdaptApi.clock().millis(), cap)) {
      markCue(player, e.block().center(), "place");
    } else if (running.size() >= cap) {
      HudStatus.show(player, this, line("full"));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    MasonRecording running = recording.remove(e.player().uuid());
    if (running != null && !running.isEmpty()) {
      saved.set(e.player(), running.encode());
    }
    replays.remove(e.player().uuid());
  }

  /** Mason's Eraser on any block of a replay takes the rest of that replay back and returns what it cost. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    List<MasonReplay> own = replays.get(player.uuid());
    if (e.isCancelled() || own == null) {
      return;
    }
    MasonReplay hit = null;
    for (MasonReplay replay : own) {
      if (replay.contains(e.block())) {
        hit = replay;
      }
    }
    ArchitectDemolition eraser = owned(ArchitectDemolition.ID, ArchitectDemolition.class);
    if (hit == null || eraser == null || Parents.level(eraser, player) <= 0) {
      return;
    }
    own.remove(hit);
    int erased = hit.erase(this, player, e.block());
    HudStatus.show(player, this, line("erased").with("count", erased + 1));
  }

  private boolean replay(PlayerRef player, MasonRecording stored, BlockRef anchor, BlockRef target, int level) {
    ArchitectPattern pattern = stored.pattern();
    if (pattern == null) {
      return false;
    }
    float yaw = player.location().yaw();
    int turns = Math.floorMod(Math.round(yaw / 90F) - stored.yawQuarter(), 4);
    boolean mirror = player.location().pitch() > getConfig().mirrorPitch;
    List<BlockRef> anchors = anchors(player, anchor, target, pattern, turns, level);
    MasonPlan plan = new MasonPlan(this, player);
    for (BlockRef copy : anchors) {
      plan.add(stored.ordered(pattern, copy, turns, mirror));
    }
    if (plan.isEmpty()) {
      HudStatus.show(player, this, line("refused").with("count", plan.refused()));
      return false;
    }
    int count = plan.size();
    long seconds = (long) Math.ceil(count / (double) Math.max(1, getConfig().blocksPerStoredSecond));
    boolean rush = ChronoTimeBottle.spendCarried(player, seconds);
    int ticks = rush ? Math.max(1, (int) Math.ceil(count / (double) getConfig().fastBlocksPerTick))
        : Math.max(1, (int) Math.ceil(stored.durationMillis() * anchors.size() / getConfig().replayPaceMultiplier / 50D));
    int pace = rush ? getConfig().fastBlocksPerTick : Math.max(1, Math.min(getConfig().fastBlocksPerTick,
        (int) Math.ceil(count / (double) ticks)));
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(pace).payFrom(new ArchitectSupplyPayment(player,
        ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)));
    plan.into(batch);
    replaying.add(player.uuid());
    batch.onDone((BuildResult result) -> landed(player, plan, result));
    if (!BuildBatches.start(batch.build())) {
      replaying.remove(player.uuid());
      return false;
    }
    Loc stand = anchor.location().add(0.5D, 0D, 0.5D);
    ChronosTemporalEcho.shade(player, stand, ticks + getConfig().shadeLingerTicks);
    cue(stand, new FxCue(ArchitectDeclarations.Cues.ECHO_MASON, FxArgs.builder().text("mode", "replay")
            .integer("ticks", ticks + getConfig().shadeLingerTicks).number("width", Math.max(pattern.width(), pattern.depth()))
            .flag("rush", rush).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .dustRing(SkillMaterial.ARCHITECT_CHALK, Math.max(pattern.width(), pattern.depth()) / 2D, 16, 0.7F)
            .particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.6F), 6, 0D, 1D, 0D, 0.3D, 0D)
            .sound(rush ? Id.minecraft("block.note_block.chime") : Id.minecraft("block.lever.click"), 0.4F,
                rush ? 1.3F : 1.2F));
    ArchitectPlain.packCard(this, stand.add(0D, 0.05D, 0D), player, PackLook.HOUR_DIAL, SkillMaterial.CHRONOS_BRASS,
        Math.max(1D, Math.min(4D, Math.max(pattern.width(), pattern.depth()))), ArchitectPlain.cardFacing(Vec3.UP), ticks);
    if (plan.refused() > 0) {
      HudStatus.show(player, this, line("refused").with("count", plan.refused()));
    }
    return true;
  }

  /** The anchor alone, or at the top level, aimed at a finished chalk guide, one anchor every recording width along it. */
  private List<BlockRef> anchors(PlayerRef player, BlockRef anchor, BlockRef target, ArchitectPattern pattern, int turns,
                                 int level) {
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    ChalkWandItem.WandData wand = ArchitectChalkLine.plannedWand(player);
    if (level < getConfig().repeatAlongGuideLevel || chalk == null || wand == null
        || !(chalk.cellAt(player, target) || chalk.cellAt(player, anchor))) {
      return List.of(anchor);
    }
    List<ChalkWandItem.Point> guide = chalk.guide(player, wand);
    int step = Math.max(1, turns % 2 == 0 ? pattern.width() : pattern.depth());
    List<BlockRef> spots = new ArrayList<>();
    for (int index = 0; index < guide.size() && spots.size() < getConfig().maxGuideCopies; index += step) {
      ChalkWandItem.Point point = guide.get(index);
      spots.add(player.world().blockAt(point.x(), point.y(), point.z()));
    }
    return spots.isEmpty() ? List.of(anchor) : spots;
  }

  private void landed(PlayerRef player, MasonPlan plan, BuildResult result) {
    replaying.remove(player.uuid());
    Set<BlockRef> laid = new HashSet<>(result.blocks());
    List<BlockRef> partners = plan.partners(laid);
    MasonReplay replay = new MasonReplay(new ArrayList<>(result.blocks()), plan.costs(laid), partners);
    if (!replay.isEmpty()) {
      List<MasonReplay> own = replays.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayList<>());
      own.add(replay);
      while (own.size() > getConfig().erasableReplays) {
        own.removeFirst();
      }
    }
    addStat(player, "architect.echo-mason.blocks", result.placed());
    if (result.stop() == BuildResult.Stop.NO_ITEMS) {
      Id missing = plan.firstMissing(laid);
      HudStatus.show(player, this, line("missing").with("item", missing == null ? "?" : missing.path().replace('_', ' ')));
    } else {
      HudStatus.show(player, ArchitectBuilds.report(result));
    }
  }

  private void markCue(PlayerRef player, Loc at, String mode) {
    cue(at, new FxCue(ArchitectDeclarations.Cues.ECHO_MASON, FxArgs.builder().text("mode", mode)
            .integer("ticks", getConfig().markTicks).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.4F), 3, 0D, 0D, 0D, 0.2D, 0D)
            .sound(Id.minecraft("block.note_block.hat"), 0.15F, "place".equals(mode) ? 1.8F : 1.4F));
  }

  private Text line(String key) {
    return Text.key(PairMessages.signatureKey(getSlot()) + "." + key);
  }

  @ConfigDescription("Record a build with a clock, then replay it anywhere: your echo places it again, paid from your supplies.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Placements one recording keeps at levels 1, 2 and 3.", impact = "Higher values record bigger pieces.")
    int[] placementsByLevel = {128, 512, 2_048};
    @ConfigDoc(value = "How many times faster than you built it a replay lays the blocks.", impact = "Higher values replay faster without stored time.")
    double replayPaceMultiplier = 4D;
    @ConfigDoc(value = "Blocks one stored second of Time in a Bottle rushes.", impact = "Higher values make rushing cheaper.")
    int blocksPerStoredSecond = 16;
    @ConfigDoc(value = "Blocks a rushed replay lays per tick, and the most any replay lays per tick.", impact = "Higher values finish rushed replays sooner and cost more per tick.")
    int fastBlocksPerTick = 64;
    @ConfigDoc(value = "Level from which a replay aimed at a finished chalk guide repeats along it.", impact = "Lower values unlock guide repeats sooner.")
    int repeatAlongGuideLevel = 3;
    @ConfigDoc(value = "Most copies one replay lays along a chalk guide.", impact = "Higher values build longer rows in one replay.")
    int maxGuideCopies = 16;
    @ConfigDoc(value = "How far you can aim the replay, in blocks.", impact = "Higher values replay further away.")
    int aimReach = 8;
    @ConfigDoc(value = "Pitch above which you look down far enough to mirror the replay, in degrees.", impact = "Lower values mirror at a shallower look.")
    float mirrorPitch = 80F;
    @ConfigDoc(value = "Ticks the echo shade stays after the last block.", impact = "Higher values keep the shade longer.")
    int shadeLingerTicks = 20;
    @ConfigDoc(value = "Ticks the record start, stop and placement marks play.", impact = "Higher values linger longer.")
    int markTicks = 10;
    @ConfigDoc(value = "How many of your latest replays Mason's Eraser can take back whole.", impact = "Higher values keep more replays erasable.")
    int erasableReplays = 8;
  }
}
