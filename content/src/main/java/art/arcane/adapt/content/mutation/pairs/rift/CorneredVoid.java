package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterRegen;
import art.arcane.adapt.content.adaptation.hunter.HunterResistance;
import art.arcane.adapt.content.adaptation.hunter.HunterSpeed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Blink out of a pack to trigger all your learned Hunter hit reactions together. A Voidborn save always triggers
 * them.
 */
public final class CorneredVoid extends PairAbility<CorneredVoid.Config> {
  private static final Id CUE = Id.adapt("rift/cornered_void");

  private static final List<Reaction> REACTIONS = List.of(
      new Reaction(HunterRegen.ID, Id.minecraft("regeneration")),
      new Reaction(HunterSpeed.ID, Id.minecraft("speed")),
      new Reaction(HunterResistance.ID, Id.minecraft("resistance")));

  public CorneredVoid(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().strengthByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && (RiftMoves.isVoidSave(e)
        || (RiftBlinkShifts.blinked(e) && !TargetRules.hostiles(this, player, RiftMoves.from(e), getConfig().reach, 1).isEmpty()))) {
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
        player.addEffect(EffectInstance.of(reaction.effect(), ticks, Math.min(getConfig().maxAmplifier, level - 1)));
        set++;
      }
    }
    if (set == 0) {
      return Outcome.MISSED;
    }
    cue(player.location(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .ring(Particles.dust(SkillMaterial.HUNTER_BLOOD, 1.0F), 0.9D, 10, 0.05D));
    return Outcome.INSTANT;
  }

  private record Reaction(Id adaptation, Id effect) {
    int level(PlayerRef player) {
      Adaptation<?> original = PairAbility.owned(adaptation, Adaptation.class);
      return original == null ? 0 : Mutations.level(original, (Adaptation<?> held) -> held.ownerEffectLevel(player.uuid()));
    }
  }

  @ConfigDescription("Blink out of a pack to trigger all your learned Hunter hit reactions together. A Voidborn save always triggers them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hostile detection radius at the start of a blink in blocks.", impact = "Larger values trigger Hunter reactions farther from a threat.")
    double reach = 6D;
    @ConfigDoc(value = "Share of the reactions' usual time they last, at levels 1, 2 and 3.", impact = "Higher values keep the reactions up longer.")
    double[] strengthByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How long each reaction lasts at full strength, in ticks.", impact = "Higher values keep every reaction up longer.")
    int reactionTicks = 60;
    @ConfigDoc(value = "Highest effect amplifier a reaction gives, whatever its level.", impact = "Higher values let high-level reactions hit harder.")
    int maxAmplifier = 2;
  }
}
