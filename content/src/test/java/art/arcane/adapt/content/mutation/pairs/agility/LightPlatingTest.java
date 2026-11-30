package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillUnarmed;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Unarmed, third ability: Light Plating lightens worn armor for Glass Cannon. */
class LightPlatingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void platedHitsInArmorStrikeHarder() {
    learn(1);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    double plain = bench.kit.hit(bench.player, zombie, 3D, false).damage();
    plating();

    assertThat(bench.kit.hit(bench.player, zombie, 3D, false).damage()).isGreaterThan(plain);
  }

  @Test
  void withoutPlatingTheHitIsPlain() {
    learn(3);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    double plain = bench.kit.hit(bench.player, zombie, 3D, false).damage();

    assertThat(bench.kit.hit(bench.player, zombie, 3D, false).damage()).isEqualTo(plain);
  }

  private void plating() {
    AdaptAttributeService.get().apply(bench.player, AgilityArmorUp.ID.toString(), "plating", Attributes.ARMOR, 4D,
        AttributeOperation.ADD_VALUE);
  }

  private void learn(int level) {
    bench.ability("agility", "unarmed", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "unarmed", TitanFists.class, 1);
  }
}
