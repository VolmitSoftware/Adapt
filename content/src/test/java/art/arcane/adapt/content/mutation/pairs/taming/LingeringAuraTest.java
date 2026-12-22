package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Chronos, third ability: the aura lingers on pets that leave it. */
class LingeringAuraTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillChronos.class, "chronos", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aLeavingPetCarriesOneHandThatRunsDownAndEnds() {
    pets.learn(1);
    pets.upgrade("taming", Alpha.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    LingeringAura aura = pets.handler(LingeringAura.class);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      aura.onTick();
      pets.bench.advance(2);
      wolf.moveTo(new Loc(pets.bench.world, 18.5D, 61D, 0.5D));
      aura.onTick();
      pets.bench.advance(2);

      List<TamingCueSpy.Sent> hands = cues.named("linger_hand");
      assertThat(hands).hasSize(1);
      assertThat(hands.getFirst().args().number("share", 0D)).isEqualTo(1D);
      aura.onTick();
      pets.bench.advance(2);
      assertThat(hands.getFirst().attach().updates()).isNotEmpty()
          .allSatisfy((FxArgs args) -> assertThat(args.number("share", 2D)).isBetween(0D, 1D));
      pets.bench.adapt.post(new PlayerQuitEvent(pets.player));

      assertThat(hands.getFirst().attach().ends()).isEqualTo(1);
      assertThat(cues.named("linger_hand")).hasSize(1);
    }
  }

  @Test
  void aPetLeavingTheAuraKeepsItsSpeed() {
    pets.learn(1);
    pets.upgrade("taming", Alpha.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    LingeringAura aura = pets.handler(LingeringAura.class);
    aura.onTick();
    pets.bench.advance(2);

    wolf.moveTo(new Loc(pets.bench.world, 18.5D, 61D, 0.5D));
    aura.onTick();
    pets.bench.advance(2);

    assertThat(wolf.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(300);
  }

  @Test
  void withoutAlphaNothingLingers() {
    pets.learn(3);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    LingeringAura aura = pets.handler(LingeringAura.class);
    aura.onTick();
    wolf.moveTo(new Loc(pets.bench.world, 30.5D, 61D, 0.5D));
    aura.onTick();
    pets.bench.advance(2);

    assertThat(wolf.hasEffect(Id.minecraft("speed"))).isFalse();
  }
}
