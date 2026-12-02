package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.content.mutation.signature.BuiltinPairs;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnarmedStealthBlockingTamingBindingsTest {
  private static final Path LANG = Path.of("..", "adapters", "tools", "assetgen", "lang");
  private static final Path SOURCES = Path.of("src", "main", "java");

  @Test
  void everyBindingHasAnOwnerAndAName() throws IOException {
    String lang = Files.readString(LANG.resolve("unarmed.json")) + Files.readString(LANG.resolve("stealth.json"))
        + Files.readString(LANG.resolve("blocking.json")) + Files.readString(LANG.resolve("taming.json"));
    List<Binding> bindings = declared();
    assertTrue(bindings.size() >= 25);
    for (Binding binding : bindings) {
      assertFalse(binding.owners().isEmpty(), binding.id() + " has no owner");
      assertTrue(lang.contains("\"" + binding.nameKey() + "\""), binding.id() + " has no name " + binding.nameKey());
    }
  }

  @Test
  void everyOwnerIsARegisteredAdaptationOrSignature() throws IOException {
    Set<Id> signatures = signatures();
    String ids;
    try (Stream<Path> files = Files.walk(SOURCES)) {
      StringBuilder found = new StringBuilder();
      for (Path file : files.filter((Path path) -> path.toString().endsWith(".java")).toList()) {
        found.append(Files.readString(file));
      }
      ids = found.toString();
    }
    for (Binding binding : declared()) {
      for (Id owner : binding.owners()) {
        if (owner.path().contains("/signature/")) {
          assertTrue(signatures.contains(owner), binding.id() + " names an unregistered signature " + owner);
        } else {
          assertTrue(ids.contains("Id ID = Id.adapt(\"" + owner.path() + "\")"),
              binding.id() + " names an unknown adaptation " + owner);
        }
      }
    }
  }

  @Test
  void sharedGesturesStayWithinTheirSkill() {
    assertTrue(UnarmedDeclarations.CLAP.ownedBy(Id.adapt("unarmed/shockwave_clap")));
    assertTrue(UnarmedDeclarations.CLAP.ownedBy(BindingOwners.pair("unarmed", "kinetics", AbilitySlot.FIRST)));
    assertTrue(StealthDeclarations.SHADOW_DECOY.ownedBy(Id.adapt("stealth/upgrade/phantom_decoy")));
    assertTrue(StealthDeclarations.SMOKE_PELLET.ownedBy(BindingOwners.pair("stealth", "excavation", AbilitySlot.FIRST)));
    assertTrue(StealthDeclarations.DECOY_SWAP.ownedBy(BindingOwners.pair("stealth", "golemancy", AbilitySlot.FIRST)));
    for (Binding binding : declared()) {
      assertEquals(binding.category().path(), binding.id().path().substring(0, binding.id().path().indexOf('/')));
    }
  }

  @Test
  void defaultsFollowTheVanillaInputUsedToday() {
    assertEquals(VanillaAction.SNEAK, UnarmedDeclarations.MEDITATE.follows());
    assertEquals(VanillaAction.SNEAK, BlockingDeclarations.PLANT.follows());
    assertEquals(VanillaAction.DROP, BlockingDeclarations.SPLIT.follows());
    assertEquals(VanillaAction.USE, TamingDeclarations.RECALL.follows());
    assertEquals(VanillaAction.ATTACK, TamingDeclarations.COMMAND.follows());
    assertEquals(VanillaAction.SWAP_HANDS, StealthDeclarations.PACK_SWAP.follows());
  }

  private static List<Binding> declared() {
    List<Binding> bindings = new ArrayList<>();
    Declarations recorder = proxy(Declarations.class, "binding", (Object[] args) -> bindings.add((Binding) args[0]));
    UnarmedDeclarations.declare(recorder);
    StealthDeclarations.declare(recorder);
    BlockingDeclarations.declare(recorder);
    TamingDeclarations.declare(recorder);
    return bindings;
  }

  private static Set<Id> signatures() {
    Set<Id> ids = new HashSet<>();
    ContentRegistrar recorder = proxy(ContentRegistrar.class, "signature", (Object[] args) ->
        ids.add(Signature.id(new MutationSlot(new SkillPair((Id) args[0], (Id) args[1]), (AbilitySlot) args[2]))));
    BuiltinPairs.register(recorder);
    return ids;
  }

  private static <T> T proxy(Class<T> type, String recorded, Consumer<Object[]> call) {
    return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
        (Object self, Method method, Object[] args) -> {
          if (method.getName().equals(recorded)) {
            call.accept(args);
          }
          if (method.getName().equals("namespace")) {
            return Id.ADAPT;
          }
          return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
        }));
  }
}
