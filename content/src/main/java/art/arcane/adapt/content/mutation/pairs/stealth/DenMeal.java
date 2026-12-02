package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Stealth leading Taming, third ability: a crouched kill heals your pets near you. */
public final class DenMeal extends PairAbility<DenMeal.Config> {
  public DenMeal(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_mutton"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = StealthKit.crouchedKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, null, e.entity().location().add(0, 0.8D, 0), Mutations.farmed(killer, e.entity()));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double heal = byLevel(getConfig().healByLevel, use.level());
    int healed = 0;
    for (LivingRef pet : StealthKit.pets(player, byLevel(getConfig().radiusByLevel, use.level()), getConfig().maxPets)) {
      if (pet.health() >= pet.maxHealth()) {
        continue;
      }
      pet.heal(heal);
      healed++;
      Loc chest = pet.location().add(0, 1, 0);
      cue(chest, new FxCue(StealthDeclarations.cue("den_meal"), StealthFx.toward(chest, use.at() == null ? chest : use.at())
              .build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.burst(Particles.HEART, 2, 0.3D));
    }
    return healed > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("A crouched kill heals your pets near you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach in blocks for the pets healed at levels 1, 2 and 3.", impact = "Higher values heal pets from farther away.")
    double[] radiusByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Health given to each pet at levels 1, 2 and 3; 2 is one heart.", impact = "Higher values heal more per kill.")
    double[] healByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Most pets healed per kill.", impact = "Higher values heal bigger packs but cost more per kill.")
    int maxPets = 8;
  }
}
