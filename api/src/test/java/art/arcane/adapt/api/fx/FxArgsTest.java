package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FxArgsTest {
  @Test
  void everyValueTypeSurvivesTheBinaryForm() {
    UUID entity = UUID.fromString("00000000-0000-0001-0000-000000000002");
    FxArgs args = FxArgs.builder()
        .number("radius", 2.5D)
        .integer("level", 3)
        .flag("crit", true)
        .vector("normal", new Vec3(0.0D, 1.0D, 0.0D))
        .color("tint", new Rgb(10, 20, 30))
        .id("block", Id.minecraft("stone"))
        .entity("target", entity)
        .text("style", "spark")
        .build();

    FxArgs decoded = FxArgs.decode(args.encode());

    assertThat(decoded).isEqualTo(args);
    assertThat(decoded.number("radius", 0.0D)).isEqualTo(2.5D);
    assertThat(decoded.integer("level", 0)).isEqualTo(3);
    assertThat(decoded.flag("crit")).isTrue();
    assertThat(decoded.vector("normal", Vec3.ZERO)).isEqualTo(new Vec3(0.0D, 1.0D, 0.0D));
    assertThat(decoded.color("tint", new Rgb(0, 0, 0))).isEqualTo(new Rgb(10, 20, 30));
    assertThat(decoded.id("block", Id.minecraft("air"))).isEqualTo(Id.minecraft("stone"));
    assertThat(decoded.entity("target", null)).isEqualTo(entity);
    assertThat(decoded.text("style", "")).isEqualTo("spark");
  }

  @Test
  void equalBagsEncodeToEqualBytesWhateverTheInsertOrder() {
    FxArgs first = FxArgs.builder().integer("a", 1).integer("b", 2).build();
    FxArgs second = FxArgs.builder().integer("b", 2).integer("a", 1).build();

    assertThat(first.encode()).isEqualTo(second.encode());
  }

  @Test
  void aBuilderFromBaseKeepsItsArgumentsAndLetsLaterPutsReplaceThem() {
    FxArgs base = FxArgs.builder().integer("a", 1).number("radius", 2.0D).build();

    FxArgs built = FxArgs.builder(base).number("radius", 5.0D).flag("b", true).build();

    assertThat(built.integer("a", 0)).isEqualTo(1);
    assertThat(built.number("radius", 0.0D)).isEqualTo(5.0D);
    assertThat(built.flag("b")).isTrue();
    assertThat(base.number("radius", 0.0D)).isEqualTo(2.0D);
  }

  @Test
  void aMissingNameGivesTheFallback() {
    assertThat(FxArgs.EMPTY.number("radius", 4.0D)).isEqualTo(4.0D);
    assertThat(FxArgs.decode(FxArgs.EMPTY.encode())).isEqualTo(FxArgs.EMPTY);
  }

  @Test
  void malformedBytesAreRefused() {
    assertThatThrownBy(() -> FxArgs.decode(new byte[] {1, 0, 1, 'a', 99}))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void bytesPastTheLimitsAreRefused() {
    byte[] tooMany = new byte[1 + (34 * 3)];
    tooMany[0] = (byte) (FxArgs.MAX_ENTRIES + 1);

    assertThatThrownBy(() -> FxArgs.decode(tooMany)).isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("More than");
  }

  @Test
  void aPutPastTheLimitsFailsWhileAssertionsAreOn() {
    FxArgs.Builder full = FxArgs.builder();
    for (int index = 0; index < FxArgs.MAX_ENTRIES; index++) {
      full.integer("n" + index, index);
    }

    assertThatThrownBy(() -> full.integer("one-more", 0)).isInstanceOf(AssertionError.class);
    assertThatThrownBy(() -> FxArgs.builder().text("label", "x".repeat(FxArgs.MAX_TEXT + 1)))
        .isInstanceOf(AssertionError.class);
    assertThatThrownBy(() -> FxArgs.builder().id("block", null)).isInstanceOf(AssertionError.class);
    assertThatThrownBy(() -> FxArgs.builder().flag("n".repeat(FxArgs.MAX_TEXT + 1), true))
        .isInstanceOf(AssertionError.class);
  }

  @Test
  void onAServerAPutPastTheLimitsIsCutOrDroppedInsteadOfThrown() throws ReflectiveOperationException, IOException {
    URL classes = FxArgs.class.getProtectionDomain().getCodeSource().getLocation();
    try (URLClassLoader server = new URLClassLoader(new URL[] {classes}, ClassLoader.getPlatformClassLoader())) {
      server.setDefaultAssertionStatus(false);
      Class<?> args = server.loadClass(FxArgs.class.getName());
      Object builder = args.getMethod("builder").invoke(null);
      Method integer = builder.getClass().getMethod("integer", String.class, int.class);
      for (int index = 0; index <= FxArgs.MAX_ENTRIES; index++) {
        integer.invoke(builder, "n" + index, index);
      }
      builder.getClass().getMethod("text", String.class, String.class).invoke(builder, "n0", "x".repeat(70));
      builder.getClass().getMethod("text", String.class, String.class).invoke(builder, "n1", null);
      Object built = builder.getClass().getMethod("build").invoke(builder);

      List<Object> names = List.copyOf((Set<?>) args.getMethod("names").invoke(built));
      assertThat(names).hasSize(FxArgs.MAX_ENTRIES).doesNotContain("n" + FxArgs.MAX_ENTRIES);
      assertThat(args.getMethod("text", String.class, String.class).invoke(built, "n0", ""))
          .isEqualTo("x".repeat(FxArgs.MAX_TEXT));
      assertThat(args.getMethod("integer", String.class, int.class).invoke(built, "n1", -1)).isEqualTo(1);
    }
  }
}
