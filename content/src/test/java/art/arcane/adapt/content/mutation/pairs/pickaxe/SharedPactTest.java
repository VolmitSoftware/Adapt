package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Swords, second ability: Shared Pact holds a breaking sword at 1 durability. */
class SharedPactTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem sword;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillSwords.class));
    bench.kit.mutate("pickaxe", "swords");
    PickaxeKit.learn(bench, "pickaxe", EternalPick.class, 1);
    sword = FakeItem.tool("iron_sword", 100).withDamage(99);
    bench.player.holding(sword);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theTopLevelAlwaysHoldsTheSword() {
    bench.kit.learn("pickaxe", "swords", AbilitySlot.SECOND, 3);

    assertThat(wear().isCancelled()).isTrue();
    assertThat(sword.damage()).isEqualTo(99);
  }

  @Test
  void theSavedSwordGetsItsOwnPactCueOnThePlayer() {
    bench.kit.learn("pickaxe", "swords", AbilitySlot.SECOND, 3);
    List<AdaptEffectEvent> pacts = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_SHARED_PACT);
    List<AdaptEffectEvent> bands = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_PACT_BAND);

    wear();

    assertThat(pacts).singleElement().satisfies((AdaptEffectEvent pact) -> assertThat(pact.entity()).isSameAs(bench.player));
    assertThat(bands).isEmpty();
  }

  @Test
  void withoutTheAbilityTheSwordBreaks() {
    assertThat(wear().isCancelled()).isFalse();
  }

  private PlayerItemDamageEvent wear() {
    return bench.adapt.post(new PlayerItemDamageEvent(bench.player, sword, 1, 1));
  }
}
