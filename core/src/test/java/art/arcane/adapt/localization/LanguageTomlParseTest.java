package art.arcane.adapt.localization;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** One start reloads the same language files several times; each text is parsed once. */
class LanguageTomlParseTest {
  @Test
  void theSameTextIsParsedOnce() {
    String raw = "[skill.agility]\nname = \"Agility\"\n";

    JsonObject first = LanguageToml.parse("data:en_US", raw);
    JsonObject again = LanguageToml.parse("jar:en_US", new String(raw.toCharArray()));

    assertThat(again).isSameAs(first);
    assertThat(first.getAsJsonObject("skill").getAsJsonObject("agility").get("name").getAsString()).isEqualTo("Agility");
  }

  @Test
  void editedTextIsParsedAgain() {
    JsonObject before = LanguageToml.parse("data:en_US", "[skill.axes]\nname = \"Axes\"\n");
    JsonObject after = LanguageToml.parse("data:en_US", "[skill.axes]\nname = \"Hatchets\"\n");

    assertThat(after).isNotSameAs(before);
    assertThat(after.getAsJsonObject("skill").getAsJsonObject("axes").get("name").getAsString()).isEqualTo("Hatchets");
  }

  @Test
  void invalidTextStillFailsEveryTime() {
    String broken = "[skill.rift\nname = \"Rift\"\n";

    assertThatThrownBy(() -> LanguageToml.parse("data:en_US", broken)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> LanguageToml.parse("data:en_US", broken)).isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("data:en_US");
  }
}
