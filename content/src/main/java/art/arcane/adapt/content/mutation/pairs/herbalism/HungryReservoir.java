package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Herbalism leading Tragoul, third ability: Hungry Shield no longer stops at your last food; past that point it takes
 * the rest of its share of a hit from your Crimson Tide blood reservoir.
 */
public final class HungryReservoir extends PairAbility<HungryReservoir.Config> implements HerbalismHungerShield.CostHook {
  private Subscription cost = Subscription.NONE;

  public HungryReservoir(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(IronStomach.ID, CrimsonTide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerBloodByLevel, level), 1), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    cost = HerbalismHungerShield.onCost(this);
  }

  @Override
  public void unregister() {
    cost.cancel();
    cost = Subscription.NONE;
    super.unregister();
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public double pay(PlayerRef player, EntityDamageEvent hit, double unpaid) {
    if (hit.isCancelled() || unpaid <= 0D || getActiveLevel(player) <= 0) {
      return 0D;
    }
    Payment payment = new Payment(unpaid);
    fire(player, null, player.location(), false, payment);
    return payment.paid;
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void feed(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.hand() == Hand.MAIN_HAND && e.startsAirItemUse() && player.isSneaking()
        && player.inventory().mainHand().isEmpty() && player.foodLevel() < 20 && getActiveLevel(player) > 0
        && fire(player, null, player.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    IronStomach stomach = PairAbility.owned(IronStomach.ID, IronStomach.class);
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    if (stomach == null || !stomach.isEnabled() || stomach.getActiveLevel(player) <= 0
        || tide == null || !tide.isEnabled() || tide.getActiveLevel(player) <= 0) {
      return Outcome.MISSED;
    }
    Payment payment = context(Payment.class);
    if (payment != null) {
      double perBlood = byLevel(getConfig().damagePerBloodByLevel, use.level());
      if (perBlood <= 0D) {
        return Outcome.MISSED;
      }
      payment.paid = Math.min(payment.unpaid, tide.draw(player, payment.unpaid / perBlood) * perBlood);
      if (payment.paid <= 0D) {
        return Outcome.MISSED;
      }
    } else if (context(PlayerInteractEvent.class) != null) {
      int food = Math.min(20 - player.foodLevel(), byLevel(getConfig().mealByLevel, use.level()));
      int affordable = Math.min(food, (int) Math.floor(tide.blood(player)));
      if (affordable <= 0) {
        return Outcome.MISSED;
      }
      double paid = tide.draw(player, affordable);
      if (paid < affordable) {
        tide.fill(player, paid);
        return Outcome.MISSED;
      }
      player.setFoodLevel(player.foodLevel() + affordable);
    } else {
      return Outcome.MISSED;
    }
    cue(player.location().add(0D, 1D, 0D), new FxCue(Id.adapt("herbalism/blood_absorb"), FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> NatureLooks.creepRig(this, player.location(), 0.2D, 0.8D, 12, Id.minecraft("red_carpet"),
            FxKind.AESTHETIC, player));
    return Outcome.INSTANT;
  }

  private static final class Payment {
    private final double unpaid;
    private double paid;

    Payment(double unpaid) {
      this.unpaid = unpaid;
    }
  }

  @ConfigDescription("Sneak and right-click the air with an empty hand to turn stored blood into food. If food runs out, blood can cover the rest of Iron Stomach's share of a non-player hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Maximum food points restored per empty-hand use.", impact = "Each restored point costs one blood.")
    int[] mealByLevel = {4, 6, 10};
    @ConfigDoc(value = "Damage soaked per point of blood at levels 1, 2 and 3.", impact = "Higher values make the reservoir last longer.")
    double[] damagePerBloodByLevel = {1D, 1.5D, 2D};
  }
}
