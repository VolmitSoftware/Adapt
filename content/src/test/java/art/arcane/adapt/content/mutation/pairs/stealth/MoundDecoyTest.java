package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Excavation, second ability: Mound Decoy packs your decoy from a soil block. */
class MoundDecoyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPackedDecoyUsesOneLooseBlockAndLeavesTheSwordInHand() {
    bench.ability("stealth", "excavation", AbilitySlot.SECOND, 3);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_sword")));
    bench.player.inventory().setItem(11, bench.platform.host().items().create(Id.minecraft("sand"), 2));
    PairTests.decoy(bench);
    assertThat(bench.player.inventory().item(11).amount()).isOne();
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_sword"));
  }

  @Test
  void aDecoyLeftWithDirtInHandIsStretchedWhereItStandsAndUsesTheDirt() {
    bench.ability("stealth", "excavation", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "excavation", AbilitySlot.SECOND, MoundDecoy.class)).isNotNull();
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("dirt")));

    EntityRef first = PairTests.decoy(bench);

    assertThat(standing().uuid()).isEqualTo(first.uuid());
    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  @Test
  void aDecoyLeftWithNoSoilInHandStaysAsItIs() {
    bench.ability("stealth", "excavation", AbilitySlot.SECOND, 3);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("stone")));

    EntityRef first = PairTests.decoy(bench);

    assertThat(standing().uuid()).isEqualTo(first.uuid());
    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(1);
  }

  private EntityRef standing() {
    return StealthShadowDecoy.of(bench.registry.getSkill("stealth")).activeDecoyAnchor(bench.player.uuid());
  }
}
