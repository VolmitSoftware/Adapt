package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Brewing, third ability: Witch Siphon pays for potion effects on killed mobs. */
class WitchSiphonTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void eachEffectPaysThreeMoreExperience() {
    bench.ability("enchanting", "brewing", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "brewing", AbilitySlot.THIRD, WitchSiphon.class)).isNotNull();
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    zombie.addEffect(EffectInstance.of(Id.minecraft("speed"), 200, 0));
    zombie.addEffect(EffectInstance.of(Id.minecraft("strength"), 200, 0));

    assertThat(Moves.death(bench, zombie, bench.player, 5).droppedExp()).isEqualTo(11);
  }

  @Test
  void theTopLevelCanDropAMatchingSplashPotion() {
    bench.ability("enchanting", "brewing", AbilitySlot.THIRD, 3);
    bench.handler("enchanting", "brewing", AbilitySlot.THIRD, WitchSiphon.class).getConfig().potionChanceByLevel = new double[]{1D, 1D, 1D};
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    zombie.addEffect(EffectInstance.of(Id.minecraft("speed"), 200, 0));

    EntityDeathEvent death = Moves.death(bench, zombie, bench.player, 5);

    assertThat(death.drops()).anyMatch((ItemRef item) -> item.type().equals(Id.minecraft("splash_potion")));
  }

  @Test
  void aCleanMobPaysAsUsual() {
    bench.ability("enchanting", "brewing", AbilitySlot.THIRD, 3);

    assertThat(Moves.death(bench, TestMob.spawn(bench.platform, "zombie", 1.5D, 0D), bench.player, 5).droppedExp()).isEqualTo(5);
  }
}
