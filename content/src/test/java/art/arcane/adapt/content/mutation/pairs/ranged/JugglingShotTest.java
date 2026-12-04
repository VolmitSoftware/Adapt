package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedFloaters;
import art.arcane.adapt.content.adaptation.ranged.upgraded.HuntersWeb;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Swords, third ability: Juggling Shot rewards a falling sword crit on a lifted target. */
class JugglingShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillSwords.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCritOnALiftedTargetDealsExtraDamage() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 1);
    lift();
    bench.player.holding(new FakeItem(Id.minecraft("iron_sword"), 1));

    assertThat(bench.kit.hit(bench.player, zombie, 6D, true).damage()).isEqualTo(8D);
  }

  @Test
  void aCritOnACreatureCagedByHuntersWebTearsItFreeAndLands() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 1);

    snare();
    bench.player.holding(new FakeItem(Id.minecraft("iron_sword"), 1));

    assertThat(webbed()).isFalse();
    assertThat(bench.kit.hit(bench.player, zombie, 6D, true).damage()).isEqualTo(8D);
  }

  @Test
  void withoutHuntersWebNothingOfYoursLiftsSoItNamesFloatersAndGivesNothing() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 3);
    archery.hit(archery.loose(), zombie, 2D);
    zombie.addEffect(EffectInstance.of(Id.minecraft("levitation"), 40, 0));
    bench.advance(2);
    bench.player.holding(new FakeItem(Id.minecraft("iron_sword"), 1));

    assertThat(bench.handler("ranged", "swords", AbilitySlot.THIRD, JugglingShot.class).getRequired())
        .containsExactly(RangedFloaters.ID);
    assertThat(bench.kit.hit(bench.player, zombie, 6D, true).damage()).isEqualTo(6D);
  }

  @Test
  void aPlainSwingGetsNothing() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 3);
    lift();
    bench.player.holding(new FakeItem(Id.minecraft("iron_sword"), 1));

    assertThat(bench.kit.hit(bench.player, zombie, 6D, false).damage()).isEqualTo(6D);
  }

  @Test
  void aTargetLiftedByNothingOfYoursGetsNothing() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 3);
    zombie.addEffect(EffectInstance.of(Id.minecraft("levitation"), 40, 0));
    bench.player.holding(new FakeItem(Id.minecraft("iron_sword"), 1));

    assertThat(bench.kit.hit(bench.player, zombie, 6D, true).damage()).isEqualTo(6D);
  }

  private void lift() {
    bench.upgrade("ranged", HuntersWeb.class, 1);
    archery.hit(archery.loose(), zombie, 2D);
    zombie.addEffect(EffectInstance.of(Id.minecraft("levitation"), 40, 0));
    bench.advance(2);
  }

  private void snare() {
    bench.upgrade("ranged", HuntersWeb.class, 3);
    FakeProjectile arrow = archery.loose();
    HuntersWeb.WEB_LEVEL.set(arrow, 3);
    archery.hit(arrow, zombie, 2D);
    bench.advance(1);
    assertThat(bench.world.blockAt(0, SignatureBench.Y + 1, 8).type()).as("caged").isEqualTo(Id.minecraft("cobweb"));
    bench.advance(2);
  }

  private boolean webbed() {
    for (int y = SignatureBench.Y; y <= SignatureBench.Y + 2; y++) {
      if (bench.world.blockAt(0, y, 8).type().equals(Id.minecraft("cobweb"))) {
        return true;
      }
    }
    return bench.world.blockAt(1, SignatureBench.Y + 1, 8).type().equals(Id.minecraft("cobweb"))
        || bench.world.blockAt(0, SignatureBench.Y + 1, 9).type().equals(Id.minecraft("cobweb"));
  }
}
