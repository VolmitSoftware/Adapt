package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillNether;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Nether, first ability: Ember Skim crosses lava on slides and dashes. */
class EmberSkimTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSlideIntoLavaFloatsAndDoesNotBurn() {
    learn(1);
    bench.world.set(0, SignatureBench.Y - 1, 0, "lava");

    AgilityParents.slide(bench);

    assertThat(bench.player.velocity().y()).isGreaterThan(0D);
    assertThat(burn().isCancelled()).isTrue();
  }

  @Test
  void aDashFallingIntoLavaCarriesToTheEdge() {
    learn(1);
    bench.world.set(0, SignatureBench.Y - 1, 0, "lava");
    bench.world.set(2, SignatureBench.Y - 1, 0, "stone");
    AgilityParents.sprintJump(bench);

    AgilityParents.leftClickAir(bench);
    bench.player.setVelocity(new Vec3(0D, -0.3D, 0D));
    bench.advance(1);

    assertThat(bench.player.velocity().x()).isGreaterThan(0D);
    assertThat(bench.player.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void theSkimEndsAfterTheBlocksTheClientCoveredThoughTheServerHoldsNoStride() {
    learn(1);
    bench.world.set(0, SignatureBench.Y - 1, 0, "lava");
    bench.player.setMovement(new Vec3(1D, 0D, 0D));
    AgilityParents.slide(bench);
    bench.player.setVelocity(Vec3.ZERO);
    bench.advance(5);
    bench.player.setVelocity(Vec3.ZERO);

    bench.advance(1);

    assertThat(bench.player.velocity().y()).isZero();
  }

  @Test
  void lavaWithoutASkimStillBurns() {
    learn(3);

    assertThat(burn().isCancelled()).isFalse();
  }

  private EntityDamageEvent burn() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.LAVA, Id.minecraft("lava"), 4D,
        FinalDamage.IDENTITY));
  }

  private void learn(int level) {
    bench.ability("agility", "nether", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
