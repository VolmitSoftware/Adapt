package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFlights;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.TameRegeneration;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Herbalism leading Taming, second ability: when you eat, your pets nearby heal for part of what the meal gave you. */
public final class SharedSupper extends PairAbility<SharedSupper.Config> {
  private static final int MORSELS = 3;

  public SharedSupper(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_beef"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !HerbalismHungryHippo.isFood(e.item().type())) {
      return;
    }
    HerbalismG3Parts.afterMeal(player, (int restored) -> fire(player, null, player.location(), false, new Meal(restored, e.item().type())));
  }

  @Override
  public Outcome run(BlockUse use) {
    Meal meal = context(Meal.class);
    PlayerRef player = use.player();
    if (meal == null) {
      return Outcome.MISSED;
    }
    double heal = meal.restored() * byLevel(getConfig().shareByLevel, use.level());
    List<LivingRef> pets = new ArrayList<>(TamePets.near(player, byLevel(getConfig().radiusByLevel, use.level())));
    pets.sort(Comparator.comparingDouble((LivingRef pet) -> pet.location().distanceSquared(player.location())));
    Loc hand = player.location().add(FxAnchors.side(player, Hand.MAIN_HAND).multiply(0.35D)).add(0D, 1D, 0D);
    int fed = 0;
    for (LivingRef pet : pets) {
      if (pet.isDead() || pet.health() >= pet.maxHealth()) {
        continue;
      }
      fed++;
      boolean morsel = fed <= MORSELS;
      int travel = travelTicks(pet.location().distance(player.location()));
      if (morsel) {
        HerbalismFlights.fly(this, player, AdaptApi.platform().host().items().create(meal.food(), 1), hand, pet,
            new FlyInSpec(1, travel, 0.6D, null).endingAt(FlyInSpec.FlightEnd.MOUTH));
      }
      AdaptApi.scheduler().runEntity(pet, () -> {
        TameRegeneration.heal(this, player, pet, heal);
        if (!morsel) {
          heartFx(player, pet);
        }
      });
      if (morsel) {
        AdaptApi.scheduler().runEntity(pet, () -> {
          if (pet.isValid() && !pet.isDead()) {
            heartFx(player, pet);
          }
        }, travel);
      }
    }
    return fed > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private void heartFx(PlayerRef player, LivingRef pet) {
    HerbalismFidelity.cue(this, pet.location().add(0D, pet.height(), 0D), "supper_heal", FxArgs.EMPTY,
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.HEART, 2, 0.3D));
  }

  /** Ticks a morsel takes to reach a pet {@code distance} blocks away. */
  static int travelTicks(double distance) {
    return (int) Math.max(8L, Math.min(16L, Math.round(6D + 0.6D * distance)));
  }

  private record Meal(int restored, Id food) {
  }

  @ConfigDescription("When you eat, your pets nearby heal for part of the food the meal gave you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach to your pets at levels 1, 2 and 3, in blocks.", impact = "Higher values feed pets further away.")
    double[] radiusByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "Health each pet regains per food point the meal gave you at levels 1, 2 and 3.", impact = "Higher values heal pets more per meal.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
  }
}
