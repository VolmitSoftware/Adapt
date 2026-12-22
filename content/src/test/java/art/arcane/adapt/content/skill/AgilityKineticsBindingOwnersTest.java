package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Every Agility and Kinetics binding names owners that exist, so the book lists it on real pages. */
class AgilityKineticsBindingOwnersTest {
  private static final Path SOURCES = Path.of("src/main/java/art/arcane/adapt/content");
  private static final Pattern ADAPTATION = Pattern.compile("static final Id ID = Id\\.adapt\\(\"([a-z0-9_/]+)\"\\);");
  private static final Pattern PAIR = Pattern.compile(
      "PairAbility\\.register\\(registrar, \"(\\w+)\", \"(\\w+)\", AbilitySlot\\.(\\w+),");

  @Test
  void everyBindingHasAnOwnerThatExists() throws IOException {
    Set<Id> known = knownOwners();
    List<Binding> bindings = Stream.concat(AgilityDeclarations.BINDINGS.stream(), Stream.of(
        KineticsDeclarations.MASS_SHIFT, KineticsDeclarations.METEOR_DIVE, KineticsDeclarations.TERMINAL_TOGGLE))
        .toList();

    for (Binding binding : bindings) {
      assertThat(binding.owners()).as(binding.id().toString()).isNotEmpty();
      assertThat(known).as(binding.id().toString()).containsAll(binding.owners());
    }
  }

  @Test
  void wallJumpIsOnTheAgilityAbilitiesThatHangOnIt() {
    assertThat(AgilityDeclarations.WALL_JUMP.ownedBy(Id.adapt("agility/wall_jump"))).isTrue();
    assertThat(AgilityDeclarations.WALL_JUMP.ownedBy(Id.adapt("mutated/agility/adapt/ranged/signature/first")))
        .isTrue();
  }

  @Test
  void eachRedesignedAbilityShowsTheKeyThatTriggersItsMove() {
    Id lookout = Id.adapt("mutated/agility/adapt/discovery/signature/first");
    Id hopscotch = Id.adapt("mutated/agility/adapt/kinetics/signature/second");
    Id runAndGun = Id.adapt("mutated/agility/adapt/ranged/signature/second");
    Id harpoon = Id.adapt("mutated/agility/adapt/seaborne/signature/second");
    assertThat(AgilityDeclarations.SUPER_JUMP.owners()).contains(lookout);
    assertThat(AgilityDeclarations.AIR_DASH.owners()).contains(hopscotch, harpoon).doesNotContain(lookout);
    assertThat(AgilityDeclarations.WALL_JUMP.owners()).doesNotContain(harpoon);
    assertThat(AgilityDeclarations.SLIDE.owners()).doesNotContain(hopscotch, runAndGun);
  }

  private static Set<Id> knownOwners() throws IOException {
    Set<Id> known = new HashSet<>();
    try (Stream<Path> files = Files.walk(SOURCES)) {
      for (Path file : files.filter((Path path) -> path.toString().endsWith(".java")).toList()) {
        String text = Files.readString(file);
        Matcher adaptation = ADAPTATION.matcher(text);
        while (adaptation.find()) {
          known.add(Id.adapt(adaptation.group(1)));
        }
        Matcher pair = PAIR.matcher(text);
        while (pair.find()) {
          known.add(Id.adapt("mutated/" + pair.group(1) + "/adapt/" + pair.group(2) + "/signature/"
              + pair.group(3).toLowerCase(Locale.ROOT)));
        }
      }
    }
    return known;
  }
}
