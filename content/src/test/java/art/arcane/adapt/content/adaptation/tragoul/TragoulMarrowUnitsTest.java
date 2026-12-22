package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;

/** Marrow absorbing a hit by spending other items than bones. */
class TragoulMarrowUnitsTest {
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");
  private static final Id BONE = Id.minecraft("bone");

  @TempDir
  Path data;

  private SignatureBench bench;
  private TragoulMarrow marrow;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class));
    TragoulMarrowArmor armor = PairAbility.owned(TragoulMarrowArmor.ID, TragoulMarrowArmor.class);
    bench.profile.getData().getSkillLine("tragoul").setAdaptation(armor, 1);
    marrow = new TragoulMarrow(armor, mock(Cooldowns.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHitIsAbsorbedByTheCostOfTheFirstUnitHeld() {
    bench.player.inventory().addItem(new FakeItem(COBBLESTONE, 3));
    bench.player.inventory().addItem(new FakeItem(BONE, 4));
    List<Double> absorbed = new ArrayList<>();
    EntityDamageEvent hit = hit();

    boolean spent = marrow.absorb(bench.player, hit, 0.5D, List.of(Id.minecraft("deepslate"), COBBLESTONE), 2,
        absorbed::add);

    assertThat(spent).isTrue();
    assertThat(hit.damage()).isCloseTo(5D, within(1.0E-9D));
    assertThat(absorbed).containsExactly(5D);
    assertThat(bench.player.inventory().contains(COBBLESTONE, 1)).isTrue();
    assertThat(bench.player.inventory().contains(BONE, 4)).isTrue();
  }

  @Test
  void tooFewUnitsAbsorbNothing() {
    bench.player.inventory().addItem(new FakeItem(COBBLESTONE, 1));
    EntityDamageEvent hit = hit();

    assertThat(marrow.absorb(bench.player, hit, 0.5D, List.of(COBBLESTONE), 2, (double amount) -> {
    })).isFalse();
    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(bench.player.inventory().contains(COBBLESTONE, 1)).isTrue();
  }

  private EntityDamageEvent hit() {
    return new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D,
        FinalDamage.IDENTITY);
  }
}
