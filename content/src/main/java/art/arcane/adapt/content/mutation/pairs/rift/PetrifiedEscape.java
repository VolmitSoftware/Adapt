package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.fx.SigilRig;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Rift leading Pickaxe, third ability: a Void Skin save hardens you with Stone Skin stacks, each stack one level of
 * Resistance as Stone Skin's tiers give.
 */
public final class PetrifiedEscape extends PairAbility<PetrifiedEscape.Config> {
  private static final Id STONE = Id.minecraft("smooth_stone");
  private static final Id CUE = Id.adapt("rift/petrified_escape");

  private static final Id RESISTANCE = Id.minecraft("resistance");

  public PetrifiedEscape(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone"));
    requires(RiftVoidSkin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, stacks(level), 1);
    statLore(v, Format.duration(getConfig().durationTicks * 50L, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && RiftMoves.isVoidSave(e)) {
      fire(player, null, e.to(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    player.addEffect(EffectInstance.of(RESISTANCE, Math.max(1, getConfig().durationTicks), stacks(use.level()) - 1)
        .withParticles(false));
    RiftFidelity.layer(player, RiftFidelity.STONE_LAYER, stacks(use.level()), null,
        Math.max(1, getConfig().durationTicks));
    cue(use.center(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player, (FxEmitter cueFx) ->
        SigilRig.dome(this, player.location(), FxKind.FUNCTIONAL, player, STONE, 1.3D, 12, true));
    return Outcome.INSTANT;
  }

  private int stacks(int level) {
    return Math.max(1, Math.min(4, byLevel(getConfig().stacksByLevel, level)));
  }

  @ConfigDescription("A Void Skin save grants Stone Skin stacks of Resistance for a short while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stone Skin stacks granted at levels 1, 2 and 3; each is one Resistance level, at most 4.", impact = "Higher values cut more damage after a save.")
    int[] stacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "How long the stacks last, in ticks.", impact = "Higher values keep the Resistance up longer.")
    int durationTicks = 200;
  }
}
