package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.viewer.Concealment;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.adaptation.brewing.BrewThrows;
import art.arcane.adapt.content.adaptation.brewing.BrewerBoundPotions;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.adaptation.brewing.PotionRecord;
import art.arcane.adapt.content.adaptation.crafting.CraftOutput;
import art.arcane.adapt.content.adaptation.crafting.CrafterHeld;
import art.arcane.adapt.content.adaptation.crafting.HeldItems;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBatches;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.content.mutation.pairs.ActivityClock;
import art.arcane.adapt.content.mutation.pairs.Burial;
import art.arcane.adapt.content.mutation.pairs.ChunkTickets;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.KillRules;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.MobGoals;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairStateCleanup;
import art.arcane.adapt.content.mutation.pairs.ProjectileReturn;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuiltinPairsTest {
  private static final List<Class<?>> HELPERS = List.of(CombatTag.class, KillRules.class, ActivityClock.class,
      MutationStore.class, ChunkTickets.class, TemporaryTerrain.class, Burial.class, Roots.class, NetherBurn.class,
      MobGoals.class, Concealment.class, FallGuard.class, MaceSmash.class, ProjectileReturn.class, CraftOutput.class,
      CrafterHeld.class, HeldItems.class, ExcavationBatches.class, AgilityMoves.class, BrewHits.class, BrewThrows.class,
      PotionRecord.class, EffectOwners.class, BrewerBoundPotions.class);

  @Test
  void registerSubscribesEveryHelperListener() {
    Set<Class<?>> owners = new HashSet<>();
    for (Object listener : listeners()) {
      Class<?> enclosing = listener.getClass().getEnclosingClass();
      if (enclosing != null) {
        owners.add(enclosing);
      }
    }
    for (Class<?> helper : HELPERS) {
      assertTrue(owners.contains(helper), helper.getSimpleName() + " has no listener registered");
    }
  }

  @Test
  void registerSubscribesEachHelperListenerOnce() {
    List<String> names = new ArrayList<>();
    for (Object listener : listeners()) {
      Class<?> enclosing = listener.getClass().getEnclosingClass();
      if (enclosing != null && HELPERS.contains(enclosing)) {
        names.add(listener.getClass().getName());
      }
    }
    assertEquals(new HashSet<>(names).size(), names.size(), "a helper listener is registered twice: " + names);
  }

  @Test
  void registerAddsCleanupForHelpersWithPlayerState() {
    long cleanups = listeners().stream().filter((Object listener) -> listener instanceof PairStateCleanup).count();
    assertTrue(cleanups >= 10, "expected the helper cleanups, found " + cleanups);
  }

  private static List<Object> listeners() {
    List<Object> listeners = new ArrayList<>();
    ContentRegistrar recorder = (ContentRegistrar) Proxy.newProxyInstance(ContentRegistrar.class.getClassLoader(),
        new Class<?>[]{ContentRegistrar.class}, (Object self, Method method, Object[] args) -> {
          if (method.getName().equals("listener") && args != null && args.length == 1) {
            listeners.add(args[0]);
          }
          if (method.getName().equals("namespace")) {
            return Id.ADAPT;
          }
          return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
        });
    BuiltinPairs.register(recorder);
    return listeners;
  }
}
