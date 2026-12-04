package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkKernel;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Rift, second ability: a hit that sets off Blood Frenzy's speed burst also makes Phase Step's blink,
 * which stands in for Rift Blink, ready again, so the burst can end in a blink away.
 */
public final class HuntedBlink extends PairAbility<HuntedBlink.Config> {
  private final Map<UUID, Long> rearmed = playerState();
  private final Map<UUID, Long> chainUntil = playerState();
  private Subscription blinks = Subscription.NONE;

  public HuntedBlink(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
    requires(BloodFrenzy.ID, PhaseStep.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().intervalMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player == null || !HunterKit.reacts(player, BloodFrenzy.ID) || HunterKit.level(player, PhaseStep.ID) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = rearmed.get(player.uuid());
    if (last == null || now - last >= byLevel(getConfig().intervalMillisByLevel, getActiveLevel(player))) {
      rearmed.put(player.uuid(), now);
      fire(player, null, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PhaseStep phase = PairAbility.owned(PhaseStep.ID, PhaseStep.class);
    if (phase == null || !phase.rearm(use.player())) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    readyPredictedBlink(player);
    cue(player, FxCue.of(HunterPairCues.HUNTED_BLINK), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player,
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  /** Clears the client's blink cooldown so the next double jump blinks at once, and carries the burst through it. */
  private void readyPredictedBlink(PlayerRef player) {
    MotionPort port = MotionLedger.port();
    if (!port.available()) {
      return;
    }
    if (blinks == Subscription.NONE) {
      blinks = port.onAct(RiftBlinkKernel.ID, this::blinked);
    }
    MotionState state = port.state(player, RiftBlinkKernel.ID);
    port.charge(player, RiftBlinkKernel.ID, state.charges(), 0);
    chainUntil.put(player.uuid(), System.currentTimeMillis() + getConfig().pipTicks * 50L);
  }

  private void blinked(PlayerRef player, MotionResult result) {
    Vec3 offset = result.displacement();
    Long until = chainUntil.get(player.uuid());
    if (offset == null || until == null || System.currentTimeMillis() > until) {
      return;
    }
    chainUntil.remove(player.uuid());
    double horizontal = Math.sqrt(offset.x() * offset.x() + offset.z() * offset.z());
    if (horizontal < 1.0E-3D) {
      return;
    }
    double speed = Math.max(0D, getConfig().chainSpeed);
    MotionLedger.port().impulse(player, new Vec3(offset.x() / horizontal * speed, 0.1D, offset.z() / horizontal * speed));
  }

  @ConfigDescription("A hit that sets off Blood Frenzy makes Phase Step's blink ready again.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Shortest time between two rearms at levels 1, 2 and 3, in milliseconds.", impact = "Lower values rearm the blink more often.")
    long[] intervalMillisByLevel = {12_000L, 9_000L, 6_000L};
    @ConfigDoc(value = "Ticks the readied blink shows at the screen edge where the client draws it.", impact = "Higher values keep the cue up longer.")
    int pipTicks = 40;
    @ConfigDoc(value = "Speed the frenzy burst keeps along the blink when the readied blink fires, in blocks per tick.", impact = "Higher values carry more of the burst through the blink.")
    double chainSpeed = 0.8D;
  }
}
