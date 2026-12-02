package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;

/** Kinetics leading Rift, first ability: your fall distance carries through an ender pearl or Rift Blink. */
public final class CarriedFall extends PairAbility<CarriedFall.Config> {
  private static final Id CUE_ARRIVE = Id.adapt("kinetics/carried_fall");
  public CarriedFall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("end_stone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().carryBlocksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef p = e.player();
    if (e.isCancelled() || getActiveLevel(p) <= 0 || p.fallDistance() < getConfig().minimumCarry
        || !(e.cause() == TeleportCause.ENDER_PEARL || blink(e))) {
      return;
    }
    fire(p, null, e.to(), false, (double) p.fallDistance());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Double fall = context(Double.class);
    if (fall == null) {
      return Outcome.MISSED;
    }
    float carried = (float) Math.min(byLevel(getConfig().carryBlocksByLevel, use.level()), fall);
    if (use.at() != null) {
      cue(use.at(), KineticsKit.cue(CUE_ARRIVE, this), FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
    }
    AdaptApi.scheduler().runEntity(p, () -> {
      if (p.isOnline() && !p.isOnGround()) {
        p.setFallDistance(p.fallDistance() + carried);
      }
    }, 1L);
    return Outcome.INSTANT;
  }

  private boolean blink(PlayerTeleportEvent e) {
    return e.cause() == TeleportCause.PLUGIN && KineticsKit.learned(RiftBlink.ID, e.player()) > 0
        && e.from().sameWorld(e.to()) && e.from().distance(e.to()) <= getConfig().blinkReach;
  }

  @ConfigDescription("Your fall distance carries through an ender pearl or Rift Blink, so a smash after one hits as if you fell the whole way.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most fall distance carried at levels 1, 2 and 3, in blocks.", impact = "Higher values let longer falls carry into the smash.")
    double[] carryBlocksByLevel = {10D, 20D, 30D};
    @ConfigDoc(value = "Least fall distance worth carrying, in blocks.", impact = "Higher values ignore small hops.")
    double minimumCarry = 1D;
    @ConfigDoc(value = "Longest plugin teleport that counts as a Rift Blink, in blocks.", impact = "Higher values carry fall through longer blinks.")
    double blinkReach = 32D;
  }
}
