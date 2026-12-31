package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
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
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Chronos, first ability: the share of your damage that Shared Pain puts on your pets is taken as
 * Borrowed Time debt, paid back at 1 health a second instead of all at once. Healing pays the debt first. A pet in
 * debt carries a sand ring at its paws that empties as it pays.
 */
public final class PackDebt extends PairAbility<PackDebt.Config> {
  private static final Id SAND_FALL = Id.minecraft("block.sand.fall");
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
    for (Debt debt : debts.values()) {
      debt.dial.end();
    }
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
        if (debts.remove(entry.getKey(), debt)) {
          debt.dial.end();
        }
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
    if (!settle(petId, debt)) {
      show(debt);
      if (!debt.dial.active()) {
        fx(debt.pet, FxPriority.AMBIENT, FxKind.AESTHETIC, null).particle(TamingLooks.sand(), 1, 0D, 0.05D, 0D, 0.1D, 0D);
      }
    }
  }

  /** Ends the debt once it is paid, with the dial's closing click; true when it ended. */
  private boolean settle(UUID petId, Debt debt) {
    if (debt.owed > 0.01D || !debts.remove(petId, debt)) {
      return false;
    }
    if (debt.dial.active()) {
      debt.dial.end();
      sfx(debt.pet.location(), Sounds.BLOCK_LEVER_CLICK, 0.35F, 1.0F, FxKind.AESTHETIC, null);
    }
    return true;
  }

  /** Brings the pet's dial to its debt, sending a new share only when it has moved a tenth or more. */
  private void show(Debt debt) {
    double share = share(debt);
    if (Math.abs(share - debt.shown) >= 0.1D) {
      debt.shown = share;
      debt.dial.update(dialArgs(share));
    }
  }

  private static double share(Debt debt) {
    return debt.cap <= 0D ? 0D : Math.max(0D, Math.min(1D, debt.owed / debt.cap));
  }

  private static FxArgs dialArgs(double share) {
    return FxArgs.builder().number("share", share).build();
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    UUID owner = e.player().uuid();
    for (Map.Entry<UUID, Debt> entry : debts.entrySet()) {
      if (owner.equals(entry.getValue().owner) && debts.remove(entry.getKey(), entry.getValue())) {
        entry.getValue().dial.end();
      }
    }
  }

  @LearnerOnly(Actor.VICTIM)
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
    if (!settle(e.entity().uuid(), debt)) {
      show(debt);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Losses losses = context(Losses.class);
    if (losses == null) {
      return Outcome.MISSED;
    }
    double cap = byLevel(getConfig().capByLevel, use.level());
    PlayerRef owner = use.player();
    int borrowed = 0;
    for (Map.Entry<LivingRef, Double> loss : losses.byPet().entrySet()) {
      LivingRef pet = loss.getKey();
      Debt debt = debts.computeIfAbsent(pet.uuid(), (UUID id) -> new Debt(pet, owner.uuid()));
      double moved = Math.min(loss.getValue(), Math.max(0D, cap - debt.owed));
      if (moved > 0D) {
        pet.heal(moved);
        debt.owed += moved;
        debt.cap = cap;
        if (borrowed < TamingLooks.PET_CAP) {
          borrow(pet, owner, borrowed == 0);
        }
        if (debt.dial.active()) {
          show(debt);
        } else {
          debt.shown = share(debt);
          debt.dial = Fx.attach(this, pet, new FxCue(TamingDeclarations.CUE_DEBT_DIAL, dialArgs(debt.shown)), FxKind.FUNCTIONAL,
              owner);
        }
        borrowed++;
      } else if (debt.owed <= 0D) {
        debts.remove(pet.uuid(), debt);
      }
    }
    return borrowed > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Sand loosening from the borrowing pet's flank and one gold paw print; the first pet of a hit carries the sound. */
  private void borrow(LivingRef pet, PlayerRef owner, boolean sound) {
    cue(pet, new FxCue(TamingDeclarations.CUE_DEBT_BORROW, FxArgs.builder().flag("sound", sound).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, owner, (FxEmitter fallback) -> {
          fallback.particle(TamingLooks.sand(), 4, 0D, 0.5D, 0D, 0.15D, 0D);
          if (sound) {
            fallback.chord(SAND_FALL, 0.4F, 1.2F, Sounds.BLOCK_LEVER_CLICK, 0.4F, 1.4F);
          }
        });
  }

  /** The health the pet still owes, 0 when it owes none. */
  double owed(LivingRef pet) {
    Debt debt = debts.get(pet.uuid());
    return debt == null ? 0D : debt.owed;
  }

  private static final class Debt {
    private final LivingRef pet;
    private final UUID owner;
    private volatile double owed;
    private volatile double cap;
    private volatile double shown;
    private volatile FxAttach dial = FxAttach.NONE;

    private Debt(LivingRef pet, UUID owner) {
      this.pet = pet;
      this.owner = owner;
    }
  }

  @ConfigDescription("Shared Pain's damage on your pets becomes debt they pay back slowly.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most debt one pet carries at levels 1, 2 and 3, in health.", impact = "Higher values defer more shared damage.")
    double[] capByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Health a pet pays back each second.", impact = "Higher values clear debt faster.")
    double paybackPerSecond = 1D;
  }
}
