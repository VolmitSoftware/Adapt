package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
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

import java.util.ArrayList;
import java.util.List;

/** Stealth leading Taming, third ability: a crouched kill heals your pets near you. */
public final class DenMeal extends PairAbility<DenMeal.Config> {
  private static final int MEAL_TICKS = 12;
  private static final int MAX_EAT_SOUNDS = 3;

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
    List<LivingRef> healed = new ArrayList<>();
    for (LivingRef pet : StealthKit.pets(player, byLevel(getConfig().radiusByLevel, use.level()), getConfig().maxPets)) {
      if (pet.health() >= pet.maxHealth()) {
        continue;
      }
      pet.heal(heal);
      healed.add(pet);
    }
    if (healed.isEmpty()) {
      return Outcome.MISSED;
    }
    fed(player, healed);
    return Outcome.INSTANT;
  }

  /** The owner alone sees crumbs fall from each healed pet's mouth and a gold glint at its flank. */
  private void fed(PlayerRef player, List<LivingRef> pets) {
    FxArgs.Builder args = FxArgs.builder().integer("count", pets.size());
    for (int index = 0; index < pets.size(); index++) {
      LivingRef pet = pets.get(index);
      args.entity("p" + index, pet.uuid()).number("h" + index, pet.height()).number("w" + index, pet.width())
          .number("y" + index, pet.location().yaw());
    }
    StealthFx.ownCue(this, player, new FxCue(StealthDeclarations.cue("den_meal"), args.build()), MEAL_TICKS, () -> {
      for (int index = 0; index < pets.size(); index++) {
        LivingRef pet = pets.get(index);
        FxEmitter fx = fx(pet.location().add(0D, pet.height() * 0.5D, 0D), FxPriority.TRAIL, FxKind.AESTHETIC, player)
            .only(player).particle(Particles.WAX_ON, 1, 0D, 0D, 0D, 0.1D, 0D);
        if (index < MAX_EAT_SOUNDS) {
          fx.sound(Sounds.ENTITY_GENERIC_EAT, 0.3F, 1.2F);
        }
      }
    });
    for (LivingRef pet : pets) {
      StealthFx.pack(this, pet.location().add(0D, pet.height() * 0.5D, 0D), player, PackLook.STAR, null, 0.3D, 6, player);
    }
  }

  @ConfigDescription("A crouched kill heals your pets near you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach in blocks for the pets healed at levels 1, 2 and 3.", impact = "Higher values heal pets from farther away.")
    double[] radiusByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "Health given to each pet at levels 1, 2 and 3; 2 is one heart.", impact = "Higher values heal more per kill.")
    double[] healByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Most pets healed per kill.", impact = "Higher values heal bigger packs but cost more per kill.")
    int maxPets = 8;
  }
}
