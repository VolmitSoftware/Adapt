package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.fx.SigilRig;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterRegen;
import art.arcane.adapt.content.adaptation.hunter.HunterResistance;
import art.arcane.adapt.content.adaptation.hunter.HunterSpeed;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/**
 * Rift leading Hunter, third ability: a Void Skin save sets off Hunter's Regen, Speed and Resistance at once, each at
 * the level you hold it, for a share of the usual time.
 */
public final class CorneredVoid extends PairAbility<CorneredVoid.Config> {
  private static final Id AMBER_GLASS = Id.minecraft("orange_stained_glass");
  private static final Id CUE = Id.adapt("rift/cornered_void");

  private static final List<Reaction> REACTIONS = List.of(
      new Reaction(HunterRegen.ID, Id.minecraft("regeneration")),
      new Reaction(HunterSpeed.ID, Id.minecraft("speed")),
      new Reaction(HunterResistance.ID, Id.minecraft("resistance")));

  private static final Rgb AMBER = new Rgb(230, 150, 40);

  public CorneredVoid(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
    requires(RiftVoidSkin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().strengthByLevel, level), 0), 1);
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
    double strength = byLevel(getConfig().strengthByLevel, use.level());
    int ticks = (int) Math.max(1L, Math.round(getConfig().reactionTicks * strength));
    int set = 0;
    for (Reaction reaction : REACTIONS) {
      int level = reaction.level(player);
      if (level > 0) {
        player.addEffect(EffectInstance.of(reaction.effect(), ticks, Math.min(getConfig().maxAmplifier, level - 1))
            .withParticles(false));
        set++;
      }
    }
    if (set == 0) {
      return Outcome.MISSED;
    }
    RiftFidelity.layer(player, RiftFidelity.FADE_LAYER, 0, AMBER, ticks);
    cue(player.location(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> {
      cueFx.particle(Particles.ANGRY_VILLAGER, 2, 0, 1.2D, 0, 0.3D, 0D);
      SigilRig.ring(this, player.location(), FxKind.AESTHETIC, player, AMBER_GLASS, 12, 0.4D, 1.7D, 10);
    });
    return Outcome.INSTANT;
  }

  private record Reaction(Id adaptation, Id effect) {
    int level(PlayerRef player) {
      Adaptation<?> original = PairAbility.owned(adaptation, Adaptation.class);
      return original == null ? 0 : Mutations.level(original, (Adaptation<?> held) -> held.ownerEffectLevel(player.uuid()));
    }
  }

  @ConfigDescription("A Void Skin save sets off all of your Hunter hit reactions at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the reactions' usual time they last, at levels 1, 2 and 3.", impact = "Higher values keep the reactions up longer.")
    double[] strengthByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How long each reaction lasts at full strength, in ticks.", impact = "Higher values keep every reaction up longer.")
    int reactionTicks = 60;
    @ConfigDoc(value = "Highest effect amplifier a reaction gives, whatever its level.", impact = "Higher values let high-level reactions hit harder.")
    int maxAmplifier = 2;
  }
}
