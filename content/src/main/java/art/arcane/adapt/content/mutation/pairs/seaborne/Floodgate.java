package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PlayerPlacements;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Seaborne leading Architect, first ability: a sneak-use of an empty bucket inside a finished Chalk Line box drains
 * the water out of its footprint from the surface to the floor, walling the open edges with the off-hand block; a
 * water bucket floods the footprint up to eye level instead. The job runs as a paced build batch and the cooldown
 * starts when it ends.
 */
public final class Floodgate extends PairAbility<Floodgate.Config> {
  private static final Id BUCKET = Id.minecraft("bucket");
  private static final Id WATER_BUCKET = Id.minecraft("water_bucket");
  private static final Id DRAIN_SOUND = Id.minecraft("item.bucket.fill");
  private static final Id FLOOD_SOUND = Id.minecraft("item.bucket.empty");
  private static final int WALL_RECORDS = 4096;

  private final PlayerPlacements walls = new PlayerPlacements("seaborne-architect-floodgate", WALL_RECORDS);
  private final Map<UUID, Long> readyAt = playerState();

  /** The marked box and which way the job runs. */
  private record Job(ArchitectChalkLine.Rect rect, boolean drain) {
  }

  public Floodgate(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sponge"));
    requires(ArchitectChalkLine.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int span = footprint(level);
    statLore(v, span + "x" + span, 1);
    statLore(v, depth(level), 2);
    statLore(v, Format.duration(getConfig().cooldownAfterJobMillis, 0), 3);
  }

  int footprint(int level) {
    return byLevel(getConfig().footprintByLevel, level);
  }

  int depth(int level) {
    return byLevel(getConfig().depthByLevel, level);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    InteractAction action = e.action();
    if (e.hand() != Hand.MAIN_HAND || !player.isSneaking()
        || (action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.RIGHT_CLICK_BLOCK)) {
      return;
    }
    Id held = player.inventory().mainHand().type();
    boolean drain = BUCKET.equals(held);
    if ((!drain && !WATER_BUCKET.equals(held)) || getActiveLevel(player) <= 0) {
      return;
    }
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    ArchitectChalkLine.Rect rect = chalk == null ? null : chalk.rectangle(player);
    Loc at = player.location();
    if (rect == null || at.blockX() < rect.min().x() || at.blockX() > rect.max().x() || at.blockZ() < rect.min().z()
        || at.blockZ() > rect.max().z()) {
      return;
    }
    e.setUseItem(UseResult.DENY);
    e.setUseBlock(UseResult.DENY);
    e.setCancelled(true);
    fire(player, null, at, false, new Job(rect, drain));
  }

  @Override
  public Outcome run(BlockUse use) {
    Job job = context(Job.class);
    if (job == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long now = System.currentTimeMillis();
    Long ready = readyAt.get(player.uuid());
    if (ready != null && now < ready) {
      if (ready != Long.MAX_VALUE) {
        HudStatus.cooldown(player, this, ready - now);
      }
      return Outcome.MISSED;
    }
    if (BuildBatches.isRunning(player)) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.upgrade.architect.master_builder.busy").resolve());
      return Outcome.MISSED;
    }
    ArchitectChalkLine.Rect rect = job.rect();
    int span = footprint(use.level());
    if (rect.max().x() - rect.min().x() + 1 > span || rect.max().z() - rect.min().z() + 1 > span) {
      say(player, "too_big", TextFormat.RED);
      return Outcome.MISSED;
    }
    int pace = Math.max(1, getConfig().blocksPerTick);
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(pace)
        .payFrom(new ArchitectSupplyPayment(player, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)));
    ItemRef off = player.inventory().offHand();
    FloodgatePlan plan = job.drain()
        ? FloodgatePlan.drain(this, player, rect, depth(use.level()), ArchitectBuilds.placedState(off), off.copyWithAmount(1), batch)
        : FloodgatePlan.flood(this, player, rect, depth(use.level()), batch);
    if (plan.unwalled()) {
      say(player, "no_block", TextFormat.GRAY);
      return Outcome.MISSED;
    }
    if (plan.steps() == 0) {
      say(player, "nothing", TextFormat.GRAY);
      return Outcome.MISSED;
    }
    readyAt.put(player.uuid(), Long.MAX_VALUE);
    batch.onDone((BuildResult result) -> finished(player, result));
    if (!BuildBatches.start(batch.build())) {
      readyAt.remove(player.uuid());
      return Outcome.MISSED;
    }
    show(player, rect, plan, job.drain(), pace);
    return Outcome.QUIET;
  }

  /** The job ended, however it ended: the walls it raised are recorded and the cooldown starts now. */
  private void finished(PlayerRef player, BuildResult result) {
    long cooldown = getConfig().cooldownAfterJobMillis;
    readyAt.put(player.uuid(), System.currentTimeMillis() + cooldown);
    HudStatus.cooldown(player, this, cooldown);
    for (BlockRef block : result.blocks()) {
      if (!block.isAir() && !block.isLiquid()) {
        walls.record(player, block);
      }
    }
  }

  private void say(PlayerRef player, String key, TextFormat color) {
    HudStatus.show(player, color + Text.key(PairMessages.signatureKey(getSlot()) + "." + key).resolve(player));
  }

  /** The chalk outline lights over the footprint while the water sinks out of it in layers, or rises into it. */
  private void show(PlayerRef player, ArchitectChalkLine.Rect rect, FloodgatePlan plan, boolean drain, int pace) {
    double level = plan.top() + 1D;
    Vec3 min = new Vec3(rect.min().x(), level, rect.min().z());
    Vec3 max = new Vec3(rect.max().x() + 1D, level, rect.max().z() + 1D);
    int ticks = Math.min(getConfig().mostCueTicks, Math.max(getConfig().leastCueTicks, (plan.steps() + pace - 1) / pace));
    double radius = Math.min(max.x() - min.x(), max.z() - min.z()) / 2D;
    Loc center = new Loc(rect.world(), (min.x() + max.x()) / 2D, level, (min.z() + max.z()) / 2D);
    cue(center, new FxCue(SeaborneDeclarations.Cues.FLOODGATE, FxArgs.builder().vector("min", min).vector("max", max)
            .flag("flood", !drain).number("drop", level - plan.bottom()).integer("walls", plan.walls())
            .integer("ticks", ticks).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .ring(Particles.SPLASH, radius, 16, 0D)
            .particle(Particles.BUBBLE_POP, 8, 0D, -0.5D, 0D, 1.5D, 0.02D)
            .dustRing(SkillMaterial.ARCHITECT_CHALK, radius, 12, 0.8F)
            .sound(drain ? DRAIN_SOUND : FLOOD_SOUND, 0.7F, drain ? 0.6F : 0.8F));
  }

  @ConfigDescription("Sneak-use an empty bucket inside a Chalk Line box to pump the water out of its footprint, walling the open edges with your off-hand block, or a water bucket to flood it to eye level.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Widest footprint side in blocks at levels 1, 2 and 3.", impact = "Higher values drain or flood bigger areas.")
    int[] footprintByLevel = {16, 24, 32};
    @ConfigDoc(value = "Deepest water drained or flooded, in blocks, at levels 1, 2 and 3.", impact = "Higher values reach deeper.")
    int[] depthByLevel = {12, 20, 32};
    @ConfigDoc(value = "Cooldown after a job finishes, in milliseconds.", impact = "Lower values let jobs follow each other sooner.")
    long cooldownAfterJobMillis = 30_000L;
    @ConfigDoc(value = "Cells drained, flooded or walled per tick, before the server-wide buildBlocksPerTick cap.", impact = "Higher values finish jobs faster.")
    int blocksPerTick = 64;
    @ConfigDoc(value = "Fewest ticks the draining look runs.", impact = "Higher values keep short jobs on screen longer.")
    int leastCueTicks = 20;
    @ConfigDoc(value = "Most ticks the draining look runs.", impact = "Lower values end the look sooner on long jobs.")
    int mostCueTicks = 200;
  }
}
