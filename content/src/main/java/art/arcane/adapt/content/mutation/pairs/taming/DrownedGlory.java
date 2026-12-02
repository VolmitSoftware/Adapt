package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Taming leading Seaborne, third ability: a kill your pet lands in water gives you Dolphin's Grace and Conduit Power. */
public final class DrownedGlory extends PairAbility<DrownedGlory.Config> {
  private static final Id DOLPHINS_GRACE = Id.minecraft("dolphins_grace");
  private static final Id CONDUIT_POWER = Id.minecraft("conduit_power");

  public DrownedGlory(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50D, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef pet = PetEvents.killer(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner != null && (e.entity().isInWater() || pet.isInWater()) && getActiveLevel(owner) > 0) {
      fire(owner, pet, owner.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = byLevel(getConfig().ticksByLevel, use.level());
    player.addEffect(EffectInstance.of(DOLPHINS_GRACE, ticks, 0));
    player.addEffect(EffectInstance.of(CONDUIT_POWER, ticks, 0));
    Loc from = use.target() == null ? player.location().add(0, 1, 0) : use.target().location().add(0, 0.5D, 0);
    GuardFx.cue(this, from, TamingDeclarations.CUE_BUBBLE_TRAIL, PetFx.span(from, player.location().add(0, 1, 0)),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx.burst(Particles.BUBBLE, 12, 0.5D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your pets' kills in water give you Dolphin's Grace and Conduit Power.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Duration of both effects at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the effects longer.")
    int[] ticksByLevel = {100, 160, 240};
  }
}
