package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The field args that give a smoke volume the Stealth smoke body. */
class StealthSmokeArgsTest {
  private static final Rgb TINT = Rgb.of(0x3A6E2A);
  private static final Rgb POTION = Rgb.of(0x8A4AB0);
  @TempDir
  Path data;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of(SkillStealth.class));
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void smokeArgsNameTheSmokeBodyAndItsTicksAndNeverSetAlpha() {
    FxArgs args = StealthFx.smokeArgs(StealthFx.smokeLook(Id.minecraft("gunpowder")), 140);

    assertThat(args.id("look", null)).isEqualTo(Id.adapt("stealth/smoke_field"));
    assertThat(args.integer("ticks", 0)).isEqualTo(140);
    assertThat(args.has("alpha")).isFalse();
    assertThat(args.has("block")).isFalse();
  }

  @Test
  void smokeArgsKeepTintPotionEmberAndSoul() {
    FxArgs look = FxArgs.builder().color("tint", TINT).color("potion", POTION).flag("ember", true).flag("soul", true)
        .number("alpha", 0D).build();

    FxArgs args = StealthFx.smokeArgs(look, 60);

    assertThat(args.color("tint", null)).isEqualTo(TINT);
    assertThat(args.color("potion", null)).isEqualTo(POTION);
    assertThat(args.flag("ember")).isTrue();
    assertThat(args.flag("soul")).isTrue();
    assertThat(args.has("alpha")).isFalse();
  }

  @Test
  void sandAmmoDustsTheBodyWithSand() {
    FxArgs args = StealthFx.smokeArgs(StealthFx.smokeLook(Id.minecraft("sand")), 60);

    assertThat(args.id("block", null)).isEqualTo(Id.minecraft("sand"));
  }

  @Test
  void theShelllessLookIsUnchanged() {
    FxArgs shellless = StealthFx.shellless(StealthFx.smokeLook(Id.minecraft("sand")));

    assertThat(shellless.number("alpha", 1D)).isZero();
    assertThat(shellless.id("ammo", null)).isEqualTo(Id.minecraft("sand"));
    assertThat(shellless.has("look")).isFalse();
  }
}
