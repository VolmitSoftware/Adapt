package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedDisarm;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPressure;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Taming leading Unarmed, first ability: your pets' bites can disarm what they bite; from level 2 they press a
 * Pressure Point, and at level 3 each pet builds its own Combo Chain on the target it bites.
 */
public final class BrawlingPack extends PairAbility<BrawlingPack.Config> {
  private static final long MOUTH_TICKS = 20L;
  private final Map<UUID, Combo> combos = new ConcurrentHashMap<>();

  public BrawlingPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
    requires(UnarmedDisarm.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().disarmChanceByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    combos.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    LivingRef pet = PetEvents.biter(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner != null && getActiveLevel(owner) > 0 && PetEvents.level(UnarmedDisarm.ID, owner) > 0) {
      fire(owner, (LivingRef) e.entity(), e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef victim = use.target();
    if (e == null || victim == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    boolean landed = false;
    if (victim instanceof MobRef && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().disarmChanceByLevel, level)) {
      landed = disarm(victim, e.damager());
    }
    if (level >= getConfig().pressureLevel) {
      UnarmedPressure.stack(victim, UnarmedPressure.SLOWNESS, getConfig().pressureMaxAmplifier, getConfig().pressureTicks);
      landed = true;
    }
    if (level >= getConfig().comboLevel) {
      long now = System.currentTimeMillis();
      UUID petId = e.damager().uuid();
      Combo previous = combos.get(petId);
      int stacks = previous != null && previous.target.equals(victim.uuid()) && now - previous.at <= getConfig().comboWindowMillis
          ? Math.min(getConfig().comboMaxStacks, previous.stacks + 1) : 1;
      combos.put(petId, new Combo(victim.uuid(), stacks, now));
      if (combos.size() > 512) {
        combos.values().removeIf((Combo combo) -> now - combo.at > getConfig().comboWindowMillis);
      }
      e.setDamage(e.damage() * (1D + ((stacks - 1) * getConfig().comboDamagePerStack)));
      landed = true;
    }
    return landed ? Outcome.INSTANT : Outcome.MISSED;
  }

  private boolean disarm(LivingRef victim, EntityRef pet) {
    EquipmentSlot hand = UnarmedDisarm.heldSlot(victim);
    if (hand == null) {
      return false;
    }
    ItemRef held = victim.equipment(hand);
    boolean drops = UnarmedDisarm.dropsTaken(victim, hand);
    victim.setEquipment(hand, AdaptApi.platform().host().items().empty());
    if (drops && PetFx.carry(pet, held)) {
      AdaptApi.scheduler().runEntity(pet, () -> {
        PetFx.release(pet);
        ItemEntityRef spat = pet.world().dropItem(pet.location().add(0, 0.5D, 0).position(), held);
        if (spat != null) {
          spat.setPickupDelay(getConfig().disarmPickupDelayTicks);
        }
      }, MOUTH_TICKS);
      return true;
    }
    ItemEntityRef dropped = drops ? victim.world().dropItem(victim.location().add(0, 1, 0).position(), held) : null;
    if (dropped != null) {
      dropped.setPickupDelay(getConfig().disarmPickupDelayTicks);
    }
    cue(victim.location().add(0, 1.1D, 0), new FxCue(TamingDeclarations.CUE_DISARM_SNAP,
            FxArgs.builder().vector("direction", victim.location().direction()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, null, (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 6, 0.3D));
    return true;
  }

  private record Combo(UUID target, int stacks, long at) {
  }

  @ConfigDescription("Your pets' bites disarm, press pressure points and build combo chains.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a bite knocks a mob's held item away at levels 1, 2 and 3.", impact = "Higher values disarm more often.")
    double[] disarmChanceByLevel = {0.05D, 0.075D, 0.1D};
    @ConfigDoc(value = "Ticks before a disarmed mob can pick its item up again.", impact = "Higher values keep it empty-handed longer.")
    int disarmPickupDelayTicks = 60;
    @ConfigDoc(value = "Ability level from which bites press a Pressure Point.", impact = "Lower values slow bitten targets sooner.")
    int pressureLevel = 2;
    @ConfigDoc(value = "Highest Slowness amplifier pressure points stack to.", impact = "Higher values slow harder.")
    int pressureMaxAmplifier = 1;
    @ConfigDoc(value = "Ticks each pressure point's Slowness lasts.", impact = "Higher values slow longer.")
    int pressureTicks = 40;
    @ConfigDoc(value = "Ability level from which each pet builds a combo.", impact = "Lower values build combos sooner.")
    int comboLevel = 3;
    @ConfigDoc(value = "Most combo stacks one pet builds on a target.", impact = "Higher values let combos hit harder.")
    int comboMaxStacks = 5;
    @ConfigDoc(value = "Extra bite damage per combo stack past the first. 0.08 is 8%.", impact = "Higher values make combos hit harder.")
    double comboDamagePerStack = 0.08D;
    @ConfigDoc(value = "Longest gap between two bites that keeps the combo, in milliseconds.", impact = "Higher values keep combos alive longer.")
    long comboWindowMillis = 3_000L;
  }
}
