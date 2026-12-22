package art.arcane.adapt.content.mutation.pairs.hunter;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Excavation, third ability: Earth Mover's wave stops throwing the creatures you are hunting. Each one
 * you hold Apex Predator stacks on, or that bleeds on your trail, is tripped where it stands and gains stacks, with
 * Earth Mover's slow on it lasting twice as long, while every other creature in the wave is thrown back as usual.
 */
public final class TrippingGround extends PairAbility<TrippingGround.Config> {
  private final Map<UUID, Long> tripped = new ConcurrentHashMap<>();
  private final Map<UUID, Choice> choices = new ConcurrentHashMap<>();
  private final Map<UUID, Integer> quarryInWave = new ConcurrentHashMap<>();
  private Subscription filter = Subscription.NONE;
  private Subscription hits = Subscription.NONE;

  public TrippingGround(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mud"));
    requires(ExcavationEarthMover.ID, ApexPredator.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    filter = ExcavationEarthMover.onWaveHit(this::choose);
    hits = ExcavationEarthMover.onHit(this::hit);
    ExcavationEarthMover.onCast(getId(), (PlayerRef player, Loc at) -> forget(player));
  }

  @Override
  public void unregister() {
    filter.cancel();
    hits.cancel();
    tripped.clear();
    choices.clear();
    quarryInWave.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.duration(byLevel(c.tripTicksByLevel, level) * 50L, 1), 1);
    statLore(v, byLevel(c.stacksByLevel, level), 2);
  }

  /**
   * Quarry are held and not thrown; everything else in the wave keeps Earth Mover's push. A player quarry is only
   * spared the throw and keeps the longer slow: never dazed, never ramped.
   */
  ExcavationEarthMover.WaveHit choose(PlayerRef owner, LivingRef target) {
    int level = getActiveLevel(owner);
    if (level <= 0 || !requirementsMet(owner) || !quarry(owner, target) || !TargetRules.harmable(this, owner, target)) {
      return ExcavationEarthMover.WaveHit.PUSH;
    }
    if (target instanceof PlayerRef) {
      return ExcavationEarthMover.WaveHit.HOLD;
    }
    Config c = getConfig();
    long now = AdaptApi.clock().tick();
    Long last = tripped.get(target.uuid());
    if ((last != null && now - last < c.perMobCooldownTicks)
        || quarryInWave.merge(owner.uuid(), 1, Integer::sum) > c.maxQuarryPerWave) {
      return ExcavationEarthMover.WaveHit.PUSH;
    }
    boolean hold = !TargetRules.isBoss(target);
    choices.put(target.uuid(), new Choice(owner.uuid(), hold));
    return hold ? ExcavationEarthMover.WaveHit.HOLD : ExcavationEarthMover.WaveHit.PUSH;
  }

  /** The creatures the wave landed on: quarry chosen above are tripped and ramped, then the wave's tally is dropped. */
  void hit(PlayerRef owner, List<LivingRef> hit) {
    int level = getActiveLevel(owner);
    for (LivingRef target : hit) {
      Choice choice = choices.get(target.uuid());
      if (choice == null || !choice.owner().equals(owner.uuid()) || level <= 0) {
        continue;
      }
      choices.remove(target.uuid(), choice);
      fire(owner, target, target.location(), false, choice);
    }
    forget(owner);
  }

  @Override
  public Outcome run(BlockUse use) {
    Choice choice = context(Choice.class);
    PlayerRef player = use.player();
    if (choice == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int level = use.level();
    int ticks = byLevel(c.tripTicksByLevel, level);
    HunterRamp.raise(player, target, byLevel(c.stacksByLevel, level));
    boolean held = choice.hold() && Roots.daze(this, target, ticks, player);
    tripped.put(target.uuid(), AdaptApi.clock().tick());
    tripped.values().removeIf((Long at) -> AdaptApi.clock().tick() - at >= c.perMobCooldownTicks);
    if (held) {
      cue(player, target, ticks);
    }
    addStat(player, "hunter.tripping-ground.held", 1);
    return Outcome.QUIET;
  }

  /** A creature the player has Apex Predator stacks on, or that is on their blood trail. */
  private boolean quarry(PlayerRef owner, LivingRef target) {
    ApexPredator apex = HunterKit.apex(owner);
    boolean ramped = apex != null
        && apex.ramps.stacks(owner.uuid(), target.uuid(), apex.getDecayMillis(), System.currentTimeMillis()) > 0;
    return ramped || HunterKit.trailed(owner, target);
  }

  private void forget(PlayerRef owner) {
    quarryInWave.remove(owner.uuid());
    Set<UUID> stale = new HashSet<>();
    choices.forEach((UUID target, Choice choice) -> {
      if (choice.owner().equals(owner.uuid())) {
        stale.add(target);
      }
    });
    stale.forEach(choices::remove);
  }

  private void cue(PlayerRef player, LivingRef target, int ticks) {
    Loc feet = target.location();
    cue(feet, new FxCue(HunterPairCues.TRIPPING_GROUND, FxArgs.builder().integer("ticks", ticks).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .ring(Particles.POOF, 0.6D, 8, 0.05D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.8F, 0.9F));
  }

  /** What the wave decided for one creature: whose quarry it is and whether it is held rather than thrown. */
  record Choice(UUID owner, boolean hold) {
  }

  @ConfigDescription("Earth Mover holds the creatures you are hunting where they stand instead of throwing them, and adds to your Apex Predator ramp on each.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a held creature cannot move or attack at levels 1, 2 and 3, in ticks.", impact = "Higher values hold quarry longer.")
    int[] tripTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Apex Predator stacks each held creature gains at levels 1, 2 and 3.", impact = "Higher values ramp quarry faster.")
    int[] stacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Time before the same creature can be tripped again, in ticks.", impact = "Lower values allow tripping it more often.")
    long perMobCooldownTicks = 120L;
    @ConfigDoc(value = "Most quarry one wave holds.", impact = "Higher values let one wave hold more creatures.")
    int maxQuarryPerWave = 3;

    public Config() {
      cooldownMillisByLevel = new long[]{0L, 0L, 0L};
    }
  }
}
