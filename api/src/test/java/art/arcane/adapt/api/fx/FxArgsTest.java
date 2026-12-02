package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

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
}
