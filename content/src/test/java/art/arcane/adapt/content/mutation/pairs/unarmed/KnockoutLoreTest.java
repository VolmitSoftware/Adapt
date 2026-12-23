package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Enchanting, second ability: Knockout Lore mends the player's enchanted armor on a bare-hand kill. */
class KnockoutLoreTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillEnchanting.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private KnockoutLore learn(int level) {
    bench.ability("unarmed", "enchanting", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "enchanting", AbilitySlot.SECOND, KnockoutLore.class);
  }

  private void wear(EquipmentSlot slot, String type, int damage, boolean enchanted) {
    FakeItem piece = FakeItem.tool(type, 200).withDamage(damage);
    if (enchanted) {
      piece.setEnchantment(Id.minecraft("protection"), 2);
    }
    bench.player.inventory().setArmor(slot, piece);
  }

  private int damage(EquipmentSlot slot) {
    return bench.player.inventory().armor(slot).damage();
  }

  @Test
  void aBareHandKillMendsEachEnchantedPieceByFourAtTheFirstLevel() {
    learn(1);
    wear(EquipmentSlot.HEAD, "iron_helmet", 50, true);
    wear(EquipmentSlot.CHEST, "iron_chestplate", 30, true);

    moves.kill(zombie);

    assertThat(damage(EquipmentSlot.HEAD)).isEqualTo(46);
    assertThat(damage(EquipmentSlot.CHEST)).isEqualTo(26);
  }

  @Test
  void theTopLevelMendsTwelve() {
    learn(3);
    wear(EquipmentSlot.FEET, "iron_boots", 50, true);

    moves.kill(zombie);

    assertThat(damage(EquipmentSlot.FEET)).isEqualTo(38);
  }

  @Test
  void aPlainMobPaysWithoutAnyEnchantedGearOfItsOwn() {
    learn(1);
    wear(EquipmentSlot.LEGS, "iron_leggings", 10, true);

    moves.kill(zombie);

    assertThat(damage(EquipmentSlot.LEGS)).isEqualTo(6);
  }

  @Test
  void anUnenchantedPieceIsNotMended() {
    learn(3);
    wear(EquipmentSlot.HEAD, "iron_helmet", 50, true);
    wear(EquipmentSlot.CHEST, "iron_chestplate", 50, false);

    moves.kill(zombie);

    assertThat(damage(EquipmentSlot.CHEST)).isEqualTo(50);
  }

  @Test
  void mendingNeverPassesFullDurability() {
    learn(3);
    wear(EquipmentSlot.HEAD, "iron_helmet", 1, true);

    moves.kill(zombie);

    assertThat(damage(EquipmentSlot.HEAD)).isZero();
  }

  @Test
  void aSwordKillMendsNothing() {
    learn(3);
    wear(EquipmentSlot.HEAD, "iron_helmet", 50, true);
    bench.player.holding(FakeItem.of("iron_sword"));

    moves.kill(zombie);

    assertThat(damage(EquipmentSlot.HEAD)).isEqualTo(50);
  }

  @Test
  void aFarmedKillMendsNothing() {
    learn(3);
    wear(EquipmentSlot.HEAD, "iron_helmet", 50, true);
    bench.adapt.post(new CreatureSpawnEvent(zombie, zombie.location(), CreatureSpawnEvent.Reason.SPAWNER));

    moves.kill(zombie);

    assertThat(damage(EquipmentSlot.HEAD)).isEqualTo(50);
  }

  @Test
  void theGlyphsRiseFromTheBody() {
    learn(1);
    wear(EquipmentSlot.HEAD, "iron_helmet", 50, true);
    List<AdaptEffectEvent> glyphs = new ArrayList<>();
    Id cue = UnarmedDeclarations.cue("lore_glyphs");
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (cue.equals(event.cue())) {
        glyphs.add(event);
      }
    });

    moves.kill(zombie);

    assertThat(glyphs).singleElement().satisfies((AdaptEffectEvent event) ->
        assertThat(event.location().position()).isEqualTo(zombie.location().position()));
  }

  @Test
  void aKillDropsNoExperience() {
    learn(3);
    wear(EquipmentSlot.HEAD, "iron_helmet", 50, true);

    moves.kill(zombie);

    assertThat(bench.world.experience()).isEmpty();
  }
}
