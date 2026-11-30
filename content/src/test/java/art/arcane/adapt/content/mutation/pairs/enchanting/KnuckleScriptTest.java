package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Unarmed, first ability: Knuckle Script inks bare fists with a weapon book. */
class KnuckleScriptTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void aSharpnessBookInksTheFistsAtTheFirstLevel() {
    bench.ability("enchanting", "unarmed", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "unarmed", AbilitySlot.FIRST, KnuckleScript.class)).isNotNull();

    ink(Moves.book("sharpness", 3), true);

    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    assertThat(Moves.hit(bench, bench.player, zombie, 1D).damage()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void smiteBitesTheUndeadAtTheTopLevel() {
    bench.ability("enchanting", "unarmed", AbilitySlot.FIRST, 3);
    ink(Moves.book("smite", 2), true);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    zombie.trait(EntityTrait.UNDEAD);

    assertThat(Moves.hit(bench, bench.player, zombie, 1D).damage()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void withoutSneakingTheBookStaysAndFistsArePlain() {
    bench.ability("enchanting", "unarmed", AbilitySlot.FIRST, 3);

    ink(Moves.book("sharpness", 3), false);

    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
    bench.player.holding(FakeItem.empty());
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    assertThat(Moves.hit(bench, bench.player, zombie, 1D).damage()).isCloseTo(1D, within(1.0E-9D));
  }

  private void ink(FakeItem book, boolean sneaking) {
    bench.player.holding(book);
    bench.player.setSneaking(sneaking);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, book, null,
        BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
