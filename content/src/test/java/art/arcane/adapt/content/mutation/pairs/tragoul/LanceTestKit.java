package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/**
 * Parent levels and kills for the pair lance tests. The parents' working levels are set directly, so no upgrade fires
 * its own lances or novas into the numbers a test reads.
 */
final class LanceTestKit {
  private LanceTestKit() {
  }

  /** Makes {@link Mutations#level} and {@link Mutations#workingLevel} answer these levels by adaptation id, 0 for any other; close it after the test. */
  @SuppressWarnings("unchecked")
  static MockedStatic<Mutations> parents(Map<Id, Integer> levels) {
    MockedStatic<Mutations> mutations = mockStatic(Mutations.class, CALLS_REAL_METHODS);
    mutations.when(() -> Mutations.level(any(Adaptation.class), any(ToIntFunction.class)))
        .thenAnswer(call -> levels.getOrDefault(((Adaptation<?>) call.getArgument(0)).getId(), 0));
    mutations.when(() -> Mutations.workingLevel(any(Adaptation.class), any(PlayerRef.class)))
        .thenAnswer(call -> levels.getOrDefault(((Adaptation<?>) call.getArgument(0)).getId(), 0));
    return mutations;
  }

  /** Kills {@code victim}, a 20 HP mob, with a blow of {@code damage} from the bench player and lets any lance land. */
  static EntityDeathEvent kill(SignatureBench bench, FakeLiving victim, double damage) {
    return kill(bench, victim, damage, 20D);
  }

  /** As {@link #kill(SignatureBench, FakeLiving, double)} for a victim of {@code maxHealth}. */
  static EntityDeathEvent kill(SignatureBench bench, FakeLiving victim, double damage, double maxHealth) {
    victim.setAttributeBase(Attributes.MAX_HEALTH, maxHealth);
    victim.setLastDamage(new LastDamage() {
      @Override
      public DamageCause cause() {
        return DamageCause.ENTITY_ATTACK;
      }

      @Override
      public EntityRef damager() {
        return bench.player;
      }

      @Override
      public double finalDamage() {
        return damage;
      }
    });
    victim.setHealth(0D);
    EntityDeathEvent death = bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, List.of(), 0));
    bench.advance(LanceAbility.DELAY_TICKS + 1);
    return death;
  }
}
