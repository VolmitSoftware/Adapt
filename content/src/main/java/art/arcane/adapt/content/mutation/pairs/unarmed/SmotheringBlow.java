package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSecondWind;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/** Unarmed leading Nether, third ability: a bare-hand kill while burning puts you out and gives Fire Resistance. */
public final class SmotheringBlow extends PairAbility<SmotheringBlow.Config> {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");

  public SmotheringBlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().resistanceTicksByLevel, level) * 50D, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef player = e.entity() instanceof PlayerRef ? null : UnarmedSecondWind.directPlayerKiller(e);
    if (player != null && UnarmedKit.bareHanded(player) && getActiveLevel(player) > 0
        && (player.fireTicks() > 0 || !Mutations.farmed(player, e.entity()))) {
      fire(player, e.entity(), e.entity().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (player.fireTicks() > 0) {
      player.setFireTicks(0);
    }
    player.addEffect(EffectInstance.of(FIRE_RESISTANCE, byLevel(getConfig().resistanceTicksByLevel, use.level()), 0));
    cue(player.location(), FxCue.of(UnarmedDeclarations.cue("smother")), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.8F, 1.2F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Finish a wild creature bare-handed to guard against fire before you enter lava. A bare-hand kill while burning also puts you out.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of Fire Resistance at levels 1, 2 and 3.", impact = "Higher values keep you fireproof longer.")
    int[] resistanceTicksByLevel = {60, 100, 160};
  }
}
