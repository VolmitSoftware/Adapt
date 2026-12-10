package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** The Mastery of the six harmful brews: a splash of one of them leaves a cloud that doses creatures walking in. */
public final class PoisonersRack {
  public static final Id ID = Id.adapt("brewing/poisoners_rack");
  public static final List<Id> MEMBERS = List.of(BrewingBlindness.ID, BrewingDarkness.ID, BrewingDecay.ID, BrewingFatigue.ID,
      BrewingHunger.ID, BrewingNausea.ID);
  /** The effects of Bottled Blindness, Darkness, Decay, Fatigue, Hunger and Nausea. */
  private static final Set<Id> BREWS = Set.of(Id.minecraft("blindness"), Id.minecraft("darkness"), Id.minecraft("wither"),
      Id.minecraft("mining_fatigue"), Id.minecraft("hunger"), Id.minecraft("nausea"));
  /** Ticks between two looks for creatures inside the cloud. */
  private static final int PULSE_TICKS = 10;

  private PoisonersRack() {
  }

  /** The six harmful brews' effects among {@code effects}, each lasting {@code fraction} of its time; empty when none. */
  public static List<EffectInstance> cloudEffects(List<EffectInstance> effects, double fraction) {
    List<EffectInstance> cloud = new ArrayList<>();
    for (EffectInstance effect : effects) {
      if (BREWS.contains(effect.type())) {
        cloud.add(Brews.stretched(effect, fraction));
      }
    }
    return cloud;
  }

  /**
   * Leaves a cloud of {@code effects} at {@code center} for {@code ticks}: every creature within {@code radius} blocks
   * gets them once, the thrower and those the thrower may not hurt excepted. {@code pulse} runs on each look.
   */
  public static void leave(Adaptation<?> gate, PlayerRef thrower, Loc center, List<EffectInstance> effects, double radius,
                           int ticks, Runnable pulse) {
    Set<UUID> dosed = new HashSet<>();
    AtomicInteger age = new AtomicInteger();
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    double reach = radius * radius;
    task.set(AdaptApi.scheduler().repeatAt(center, () -> {
      if (age.getAndAdd(PULSE_TICKS) >= ticks) {
        TaskHandle running = task.get();
        if (running != null) {
          running.cancel();
        }
        return;
      }
      pulse.run();
      for (EntityRef near : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
        if (near instanceof LivingRef living && living.location().distanceSquared(center) <= reach && dosed.add(living.uuid())) {
          AdaptApi.scheduler().runEntity(living, () -> Brews.dose(gate, thrower, living, effects));
        }
      }
    }, PULSE_TICKS, PULSE_TICKS));
  }
}
