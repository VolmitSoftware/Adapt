package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Chronos, first ability: the share of your damage that Shared Pain puts on your pets is taken as
 * Borrowed Time debt, paid back at 1 health a second instead of all at once. Healing pays the debt first.
 */
public final class PackDebt extends PairAbility<PackDebt.Config> {
  private final SharedPainWatch watch = new SharedPainWatch();
  private final Map<UUID, Debt> debts = new ConcurrentHashMap<>();

  public PackDebt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hopper"));
    requires(BloodBond.ID, ChronosBorrowedTime.ID);
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    debts.clear();
    super.unregister();
  }

  @Override
  public boolean hasTickDemand() {
    return !debts.isEmpty();
  }

  @Override
  public void onTick() {
    for (Map.Entry<UUID, Debt> entry : debts.entrySet()) {
      Debt debt = entry.getValue();
      LivingRef pet = debt.pet;
      if (!pet.isValid() || pet.isDead()) {
        debts.remove(entry.getKey(), debt);
        continue;
      }
      AdaptApi.scheduler().runEntity(pet, () -> collect(entry.getKey(), debt));
    }
  }

  private void collect(UUID petId, Debt debt) {
    double pay = Math.min(getConfig().paybackPerSecond, debt.owed);
    double room = Math.max(0D, debt.pet.health() - 1D);
    debt.pet.setHealth(debt.pet.health() - Math.min(pay, room));
    debt.owed -= pay;
    if (debt.owed <= 0.01D) {
      debts.remove(petId, debt);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef owner && getActiveLevel(owner) > 0 && PetEvents.level(ChronosBorrowedTime.ID, owner) > 0) {
      watch.before(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef owner)) {
      return;
    }
    Map<LivingRef, Double> losses = watch.after(e);
    if (!losses.isEmpty() && !e.isCancelled()) {
      fire(owner, null, owner.location(), false, new Losses(losses));
    }
  }

  private record Losses(Map<LivingRef, Double> byPet) {
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityRegainHealthEvent e) {
    Debt debt = debts.get(e.entity().uuid());
    if (debt == null || e.amount() <= 0D) {
      return;
    }
    double paid = Math.min(e.amount(), debt.owed);
    debt.owed -= paid;
    e.setAmount(e.amount() - paid);
    if (debt.owed <= 0.01D) {
      debts.remove(e.entity().uuid(), debt);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Losses losses = context(Losses.class);
    if (losses == null) {
      return Outcome.MISSED;
    }
    double cap = byLevel(getConfig().capByLevel, use.level());
    int borrowed = 0;
    for (Map.Entry<LivingRef, Double> loss : losses.byPet().entrySet()) {
      LivingRef pet = loss.getKey();
      Debt debt = debts.computeIfAbsent(pet.uuid(), (UUID id) -> new Debt(pet));
      double moved = Math.min(loss.getValue(), Math.max(0D, cap - debt.owed));
      if (moved > 0D) {
        pet.heal(moved);
        debt.owed += moved;
        GuardFx.layer(pet, LayerSpec.of(TamingDeclarations.LAYER_DEBT).value((int) Math.round(100D * debt.owed / cap)));
        borrowed++;
      } else if (debt.owed <= 0D) {
        debts.remove(pet.uuid(), debt);
      }
    }
    return borrowed > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** The health the pet still owes, 0 when it owes none. */
  double owed(LivingRef pet) {
    Debt debt = debts.get(pet.uuid());
    return debt == null ? 0D : debt.owed;
  }

  private static final class Debt {
    private final LivingRef pet;
    private volatile double owed;

    private Debt(LivingRef pet) {
      this.pet = pet;
    }
  }

  @ConfigDescription("Shared Pain's damage on your pets becomes debt they pay back slowly.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most debt one pet carries at levels 1, 2 and 3, in health.", impact = "Higher values defer more shared damage.")
    double[] capByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Health a pet pays back each second.", impact = "Higher values clear debt faster.")
    double paybackPerSecond = 1D;
  }
}
