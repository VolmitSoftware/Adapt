package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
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
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Unarmed leading Agility, third ability: Skyrunner wall jumps, mid-air jumps and air dashes, Slipstream slides and
 * Untouchable rolls add an Unbroken Combo stack and restart its window, a dodged projectile two. Moves stop short of the
 * combo's maximum, count only near a foe, and a movement counts only after the player has covered ground since the last.
 */
public final class RunningCount extends PairAbility<RunningCount.Config> {
  static final Id CUE = UnarmedDeclarations.cue("running_count");

  private final Map<UUID, Count> counts = playerState();
  private final List<Subscription> hooks = new ArrayList<>();

  public RunningCount(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    requires(UnbrokenCombo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().capByLevel, level), 1);
    statLore(v, Format.duration((double) byLevel(getConfig().intervalMillisByLevel, level), 1), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    hooks.add(Skyrunner.onMove((PlayerRef player, Skyrunner.Move move) -> {
      if (move != Skyrunner.Move.HIGH_JUMP) {
        moved(player, 1, true);
      }
    }));
    hooks.add(Slipstream.onSlide((PlayerRef player) -> moved(player, 1, true)));
    hooks.add(Untouchable.onDodge((PlayerRef player, Untouchable.Dodge dodge) ->
        moved(player, dodge == Untouchable.Dodge.PROJECTILE ? getConfig().dodgeStacks : 1, false)));
  }

  @Override
  public void unregister() {
    hooks.forEach(Subscription::cancel);
    hooks.clear();
    counts.clear();
    super.unregister();
  }

  /** A move that may count: {@code travels} moves must have covered ground since the last stack. */
  private void moved(PlayerRef player, int stacks, boolean travels) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    Loc at = player.location();
    Count last = counts.get(player.uuid());
    if (last != null && (AdaptApi.clock().tick() - last.tick < byLevel(getConfig().intervalMillisByLevel, level) / 50L
        || travels && flatDistance(last.at, at) < getConfig().minTravel)) {
      return;
    }
    if (UnarmedKit.hostileFoes(this, player, at, getConfig().foeRange, 1).isEmpty()) {
      return;
    }
    fire(player, null, at, false, new Stacks(stacks));
  }

  @Override
  public Outcome run(BlockUse use) {
    Stacks move = context(Stacks.class);
    PlayerRef player = use.player();
    UnbrokenCombo combo = UnarmedKit.combo(player);
    if (move == null || combo == null) {
      return Outcome.MISSED;
    }
    int cap = Math.min(byLevel(getConfig().capByLevel, use.level()), UnarmedKit.maxStacks(player) - getConfig().belowMax);
    int add = Math.min(move.count(), cap - UnarmedKit.stacks(player));
    if (add > 0) {
      combo.addStacks(player, add);
    } else if (!UnarmedKit.holdCombo(player)) {
      return Outcome.MISSED;
    }
    counts.put(player.uuid(), new Count(AdaptApi.clock().tick(), player.location()));
    addStat(player, "unarmed.running-count.stacks", Math.max(0, add));
    show(player, UnarmedKit.stacks(player), Math.max(1, cap));
    return Outcome.QUIET;
  }

  private void show(PlayerRef player, int stacks, int cap) {
    Vec3 hand = FxAnchors.handOffset(player, Hand.MAIN_HAND);
    cue(player, new FxCue(CUE, FxArgs.builder().integer("stacks", stacks).integer("cap", cap).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.CRIT, 2, hand.x(), hand.y(), hand.z(), 0.05D, 0.05D)
            .sound(Sounds.UI_BUTTON_CLICK, 0.2F, 1.6F));
  }

  private static double flatDistance(Loc from, Loc to) {
    if (!from.sameWorld(to)) {
      return Double.MAX_VALUE;
    }
    double dx = to.x() - from.x();
    double dz = to.z() - from.z();
    return Math.sqrt(dx * dx + dz * dz);
  }

  /** The stacks one move is worth, carried into {@link #run}. */
  record Stacks(int count) {
  }

  record Count(long tick, Loc at) {
  }

  @ConfigDescription("Wall jumps, air dashes, slides and dodged projectiles add Unbroken Combo stacks and keep the combo alive.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most combo stacks moves can build at levels 1, 2 and 3.", impact = "Higher values arrive with a bigger combo.")
    int[] capByLevel = {3, 5, 7};
    @ConfigDoc(value = "Stacks below Unbroken Combo's maximum that moves always stop at.", impact = "Lower values let moves fill more of the combo.")
    int belowMax = 3;
    @ConfigDoc(value = "Least time between two move stacks at levels 1, 2 and 3, in milliseconds.", impact = "Lower values stack faster.")
    long[] intervalMillisByLevel = {500L, 400L, 300L};
    @ConfigDoc(value = "Stacks a dodged projectile adds.", impact = "Higher values reward dodging more.")
    int dodgeStacks = 2;
    @ConfigDoc(value = "Blocks within which a hostile mob or a player you may hurt must be for a move to count.", impact = "Higher values count moves farther from the fight.")
    double foeRange = 12D;
    @ConfigDoc(value = "Blocks of ground a movement must cover since the last move stack.", impact = "Higher values need longer moves.")
    double minTravel = 2D;
  }
}
