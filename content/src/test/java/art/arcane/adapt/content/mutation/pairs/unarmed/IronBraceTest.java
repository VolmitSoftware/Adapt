package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Kinetics, third ability: Iron Brace braces you when hit mid combo. */
class IronBraceTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillKinetics.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private IronBrace learn(int level) {
    bench.ability("unarmed", "kinetics", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "kinetics", AbilitySlot.THIRD, IronBrace.class);
  }

  private void struck() {
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
  }

  @Test
  void aHitMidComboBracesYouAtTheFirstLevel() {
    learn(1);
    moves.combo(zombie, 1, 3);

    struck();

    assertThat(bench.player.modifiers(Attributes.KNOCKBACK_RESISTANCE)).isNotEmpty();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theBraceWearsOffAfterTwoSecondsAtTheFirstLevel() {
    learn(1);
    moves.combo(zombie, 1, 3);

    struck();
    bench.advance(41);

    assertThat(bench.player.modifiers(Attributes.KNOCKBACK_RESISTANCE)).isEmpty();
  }

  @Test
  void aShortComboDoesNotBrace() {
    learn(3);
    moves.combo(zombie, 1, 2);

    struck();

    assertThat(bench.player.modifiers(Attributes.KNOCKBACK_RESISTANCE)).isEmpty();
  }
}
