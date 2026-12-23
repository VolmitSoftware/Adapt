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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingPerfectGuard;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RecentStep;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Blocking, second ability: a Perfect Guard against a melee hit lifts the player and sets a block of
 * the first full block stack in the hotbar under their feet; each further Perfect Guard while they stand on it adds
 * one more, up to the level's height, and shoves the mobs beside the column back. The step costs nothing, drops
 * nothing, stands a while after its last rise, then sinks a block at a time; the cooldown starts once it is gone.
 */
public final class BastionStep extends PairAbility<BastionStep.Config> {
  private static final Id SCAFFOLDING = Id.minecraft("scaffolding");
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "bastion_step");
  private final Map<UUID, Step> steps = playerState();
  private final Map<UUID, Long> readyAt = playerState();
  private final Map<UUID, EntityDamageByEntityEvent> lastGuard = playerState();
  private Subscription perfectGuards = Subscription.NONE;
  private Subscription mirrorGuards = Subscription.NONE;

  public BastionStep(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_stairs"));
  }

  private record Guard(boolean againstPlayer) {
  }

  /** One player's step: its column base, block, the leases bottom first, and when it last rose. */
  private static final class Step {
    private final BlockRef base;
    private final BlockStateRef state;
    private final List<TemporaryTerrain.Lease> blocks = new ArrayList<>();
    private boolean againstPlayer;
    private boolean sinking;
    private boolean rising;
    private int sinceRise;
    private int untilSink;

    private Step(BlockRef base, BlockStateRef state, boolean againstPlayer) {
      this.base = base;
      this.state = state;
      this.againstPlayer = againstPlayer;
    }

    private int height() {
      return blocks.size();
    }
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
    perfectGuards = BlockingPerfectGuard.onPerfectGuard(this::guarded);
    mirrorGuards = MirrorGuard.onCancel(this::guarded);
  }

  @Override
  public void unregister() {
    perfectGuards.cancel();
    mirrorGuards.cancel();
    steps.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** The cooldown runs from the end of the sink, not from the first rise, so the engine keeps none. */
  @Override
  public long cooldownMillis(int level) {
    return 0L;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Integer.toString(byLevel(getConfig().maxHeightByLevel, level)), 1);
    statLore(v, Format.duration(byLevel(getConfig().standMillisByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().shoveBlocksByLevel, level), 0), 3);
    statLore(v, Format.duration(getConfig().cooldownAfterSink(level), 0), 4);
    statLore(v, onOff(byLevel(getConfig().rangedRisesByLevel, level) > 0), 5);
  }

  private void guarded(PlayerRef player, EntityDamageByEntityEvent hit) {
    if (lastGuard.put(player.uuid(), hit) == hit) {
      return;
    }
    int level = getActiveLevel(player);
    // Mirror Guard has already turned a reflected shot's shooter to the defender, so the causing entity comes first.
    LivingRef attacker = hit.causingEntity() instanceof LivingRef causer ? causer : BlockingParry.attacker(hit.damager());
    if (level <= 0 || attacker == null || attacker.uuid().equals(player.uuid())) {
      return;
    }
    boolean againstPlayer = attacker instanceof PlayerRef;
    Step step = steps.get(player.uuid());
    if (hit.damager() instanceof ProjectileRef
        && (step == null || byLevel(getConfig().rangedRisesByLevel, level) <= 0 || !onStep(player, step))) {
      return;
    }
    if (step != null) {
      if (!step.sinking && onStep(player, step)) {
        rise(player, step, level, againstPlayer);
      }
      return;
    }
    if (System.currentTimeMillis() >= readyAt.getOrDefault(player.uuid(), 0L)) {
      fire(player, attacker, player.location(), false, new Guard(againstPlayer));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Guard guard = context(Guard.class);
    PlayerRef player = use.player();
    BlockStateRef state = stepBlock(player);
    if (guard == null || state == null || steps.containsKey(player.uuid()) || !RecentStep.grounded(player)) {
      return Outcome.MISSED;
    }
    BlockRef feet = player.world().blockAt(player.location());
    BlockRef below = feet.relative(0, -1, 0);
    if (below.isAir() || below.isLiquid() || TemporaryBlocks.isHeld(below) || SCAFFOLDING.equals(below.type())) {
      return Outcome.MISSED;
    }
    Step step = new Step(feet, state, guard.againstPlayer());
    steps.put(player.uuid(), step);
    if (!rise(player, step, use.level(), guard.againstPlayer())) {
      steps.remove(player.uuid(), step);
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(player, () -> watch(player, step), getConfig().watchTicks);
    return Outcome.QUIET;
  }

  /** Lifts the player and lays the next block under them a few ticks later, once their feet clear it. */
  private boolean rise(PlayerRef player, Step step, int level, boolean againstPlayer) {
    step.againstPlayer |= againstPlayer;
    int cap = step.againstPlayer ? Math.min(getConfig().pvpHeight, byLevel(getConfig().maxHeightByLevel, level))
        : byLevel(getConfig().maxHeightByLevel, level);
    BlockRef cell = step.base.relative(0, step.height(), 0);
    if (step.rising || step.height() >= cap || !cell.relative(0, 2, 0).isAir() || !(cell.isAir() || cell.isReplaceable())
        || !canBlockPlace(player, cell.location())) {
      return false;
    }
    step.rising = true;
    player.setVelocity(player.velocity().withY(getConfig().liftVelocity));
    AdaptApi.scheduler().runAt(cell.location(), () -> lay(player, step, cell, level), getConfig().placeDelayTicks);
    return true;
  }

  private void lay(PlayerRef player, Step step, BlockRef cell, int level) {
    step.rising = false;
    if (steps.get(player.uuid()) != step || !player.isOnline()) {
      return;
    }
    int life = ticks(byLevel(getConfig().standMillisByLevel, level)) * Math.max(1, byLevel(getConfig().maxHeightByLevel, level))
        + (getConfig().sinkTicksPerBlock * 4) + getConfig().leaseGraceTicks;
    TemporaryTerrain.Lease lease = terrain.place(player, List.of(new TemporaryTerrain.BlockChange(cell, step.state)), life,
        new TemporaryTerrain.Rules(true, true, getConfig().playerGap, false, false, null));
    if (lease == null || lease.cells().isEmpty()) {
      if (step.height() == 0) {
        steps.remove(player.uuid(), step);
      }
      return;
    }
    step.blocks.add(lease);
    step.sinceRise = 0;
    addStat(player, "architect.bastion-step.rises", 1);
    shove(player, step, level);
    Id sound = FreeClimb.materialSound(cell, "place");
    cue(step.base.location().add(0.5D, 0D, 0.5D), new FxCue(ArchitectDeclarations.Cues.BASTION_STEP,
            args(step, false, sound)), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(step.state), 8, 0.5D)
            .sound(sound, 0.9F, 0.9F));
  }

  private FxArgs args(Step step, boolean sink, Id sound) {
    return FxArgs.builder().id("block", step.state.placementItem()).integer("height", step.height())
        .flag("sink", sink).id("sound", sound).build();
  }

  /** Mobs touching the column are pushed away from it. */
  private void shove(PlayerRef player, Step step, int level) {
    double reach = 0.5D + getConfig().shoveReach;
    double cx = step.base.x() + 0.5D;
    double cz = step.base.z() + 0.5D;
    Box around = new Box(cx - reach, step.base.y() - 1D, cz - reach, cx + reach, step.base.y() + step.height() + 2D, cz + reach);
    for (EntityRef entity : step.base.world().entitiesIn(around, (EntityRef found) -> found instanceof LivingRef
        && !(found instanceof PlayerRef))) {
      LivingRef mob = (LivingRef) entity;
      double dx = mob.location().x() - cx;
      double dz = mob.location().z() - cz;
      if ((dx * dx) + (dz * dz) <= reach * reach && TargetRules.movable(player, mob) && !TargetRules.isAlly(player, mob)) {
        BlockingBulwarkBash.shove(this, player, mob, byLevel(getConfig().shoveBlocksByLevel, level), 0);
      }
    }
  }

  /** Watches the step: it starts to sink after its stand time or once the player leaves it, then drops a block a beat. */
  private void watch(PlayerRef player, Step step) {
    if (steps.get(player.uuid()) != step) {
      return;
    }
    int level = Math.max(1, getActiveLevel(player));
    if (!player.isOnline() || player.isDead()) {
      finish(player, step, level);
      return;
    }
    step.sinceRise += getConfig().watchTicks;
    step.untilSink -= getConfig().watchTicks;
    if (!step.sinking && !step.rising) {
      long stand = step.againstPlayer ? getConfig().pvpStandMillis : byLevel(getConfig().standMillisByLevel, level);
      if (step.height() == 0 || !onStep(player, step) || step.sinceRise * 50L >= stand) {
        step.sinking = true;
        step.untilSink = 0;
      }
    }
    if (step.sinking && step.untilSink <= 0) {
      TemporaryTerrain.Lease top = step.blocks.isEmpty() ? null : step.blocks.remove(step.blocks.size() - 1);
      if (top != null) {
        BlockRef cell = top.cells().isEmpty() ? step.base : top.cells().get(0);
        top.release();
        Id sound = Id.minecraft("block.stone.step");
        cue(cell.location().add(0.5D, 0D, 0.5D), new FxCue(ArchitectDeclarations.Cues.BASTION_STEP, args(step, true, sound)),
            FxPriority.COMBAT, FxKind.AESTHETIC, player,
            (FxEmitter fallback) -> fallback
                .burst(Particles.blockCrack(step.state), 4, 0.4D)
                .sound(sound, 0.6F, 0.8F));
      }
      step.untilSink = getConfig().sinkTicksPerBlock;
      if (step.blocks.isEmpty()) {
        finish(player, step, level);
        return;
      }
    }
    AdaptApi.scheduler().runEntity(player, () -> watch(player, step), getConfig().watchTicks);
  }

  private void finish(PlayerRef player, Step step, int level) {
    for (TemporaryTerrain.Lease lease : step.blocks) {
      lease.release();
    }
    step.blocks.clear();
    if (!steps.remove(player.uuid(), step)) {
      return;
    }
    long cooldown = getConfig().cooldownAfterSink(level);
    readyAt.put(player.uuid(), System.currentTimeMillis() + cooldown);
    if (cooldown >= 1_000L && player.isOnline()) {
      HudStatus.cooldown(player, this, cooldown);
    }
  }

  /** Whether the player stands on or just above the column's top. */
  private static boolean onStep(PlayerRef player, Step step) {
    Loc at = player.location();
    return at.blockX() == step.base.x() && at.blockZ() == step.base.z() && at.y() >= step.base.y() + step.height() - 0.01D
        && at.y() <= step.base.y() + step.height() + 1.5D;
  }

  /** The first full block stack in the hand, then the hotbar, as a block state; null when none. */
  private static BlockStateRef stepBlock(PlayerRef player) {
    int slot = PlantedRampart.blockSlot(player);
    return slot < 0 ? null : ArchitectBuilds.placedState(player.inventory().item(slot));
  }

  private static int ticks(long millis) {
    return (int) Math.max(1L, millis / 50L);
  }

  @ConfigDescription("Each Perfect Guard raises a step of your blocks under you and shoves the mobs beside it back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Tallest the step grows at levels 1, 2 and 3, in blocks.", impact = "Higher values lift you farther out of reach.")
    int[] maxHeightByLevel = {2, 3, 3};
    @ConfigDoc(value = "How long the step stands after its last rise at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold you up longer.")
    long[] standMillisByLevel = {8_000L, 10_000L, 12_000L};
    @ConfigDoc(value = "How far mobs beside the column are shoved at levels 1, 2 and 3, in blocks.", impact = "Higher values clear more room.")
    double[] shoveBlocksByLevel = {2D, 2D, 3D};
    @ConfigDoc(value = "Whether a blocked shot while on the step raises it too, at levels 1, 2 and 3 (1 on, 0 off).", impact = "On lets archers lift you too.")
    int[] rangedRisesByLevel = {0, 0, 1};
    @ConfigDoc(value = "Ticks between each block the step sinks.", impact = "Higher values lower you more slowly.")
    int sinkTicksPerBlock = 5;
    @ConfigDoc(value = "Tallest a step raised by a guard against a player grows, in blocks.", impact = "Higher values favour the guard in duels.")
    int pvpHeight = 1;
    @ConfigDoc(value = "How long a step raised against a player stands, in milliseconds.", impact = "Higher values favour the guard in duels.")
    long pvpStandMillis = 3_000L;
    @ConfigDoc(value = "Upward speed the rise gives you, in blocks per tick.", impact = "Higher values jump you higher before the block sets.")
    double liftVelocity = 0.42D;
    @ConfigDoc(value = "Ticks after the lift before the block sets under you.", impact = "Lower values set it sooner; too low sets it inside you.")
    int placeDelayTicks = 5;
    @ConfigDoc(value = "How far from the column's side mobs are shoved, in blocks.", impact = "Higher values shove a wider ring.")
    double shoveReach = 1.2D;
    @ConfigDoc(value = "The step stays open while another player stands within this many blocks.", impact = "Rarely needs changing.")
    int playerGap = 1;
    @ConfigDoc(value = "Ticks between checks of a standing step.", impact = "Rarely needs changing.")
    int watchTicks = 2;
    @ConfigDoc(value = "Ticks the blocks stay held past their longest stand, so the sink always runs first.", impact = "Rarely needs changing.")
    int leaseGraceTicks = 40;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }

    long cooldownAfterSink(int level) {
      return byLevel(cooldownMillisByLevel, level);
    }
  }
}
