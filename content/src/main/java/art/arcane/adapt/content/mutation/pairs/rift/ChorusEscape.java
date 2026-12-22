package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.rift.RiftVoidEscape;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/** Chorus fruit pays directly for Void Skin or Voidborn, including with a full backpack. */
public final class ChorusEscape extends PairAbility<ChorusEscape.Config> {
  private static final Id CUE = Id.adapt("rift/chorus_escape");

  private Subscription offer = Subscription.NONE;

  public ChorusEscape(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
    requires(RiftVoidSkin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, fruit(level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    offer.cancel();
    offer = RiftVoidEscape.offerFruit((PlayerRef player) -> {
      int level = getActiveLevel(player);
      return level <= 0 ? null : new RiftVoidEscape.FruitPayment(fruit(level),
          (PlayerRef saved) -> fire(saved, null, saved.location(), false));
    });
  }

  @Override
  public void unregister() {
    offer.cancel();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    cue(use.center(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter cueFx) -> cueFx
        .particle(Particles.PORTAL, 16, 0, 0.8D, 0, 0.4D, 0.2D)
        .particle(Particles.WITCH, 4, 0, 1.0D, 0, 0.3D, 0D));
    return Outcome.INSTANT;
  }

  private int fruit(int level) {
    return Math.max(1, byLevel(getConfig().fruitByLevel, level));
  }

  @ConfigDescription("Void Skin and Voidborn use ordinary chorus fruit before pearls. A failed escape returns the same fruit, even if every slot was occupied.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chorus fruit spent in place of one ender pearl, at levels 1, 2 and 3.", impact = "Higher values make each save cost more fruit.")
    int[] fruitByLevel = {3, 2, 1};
  }
}
