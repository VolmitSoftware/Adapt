package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Chronos, third ability: Last Draught drinks a healing brew when Hourglass Guard saves you. */
class LastDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillChronos.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aSaveDrinksTheRegenerationBrewInTheHotbar() {
    bench.ability("brewing", "chronos", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "chronos", AbilitySlot.THIRD, LastDraught.class);
    bench.player.inventory().setItem(3, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "regeneration"));
    guardSaves();

    lethalHit();

    assertThat(bench.player.effect(BrewTestKit.REGENERATION)).isEqualTo(EffectInstance.of(BrewTestKit.REGENERATION, 900, 0));
    assertThat(bench.player.inventory().item(3).type()).isEqualTo(Id.minecraft("glass_bottle"));
  }

  @Test
  void theTopLevelDoublesThePotion() {
    bench.ability("brewing", "chronos", AbilitySlot.THIRD, 3);
    bench.player.inventory().setItem(3, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "regeneration"));
    guardSaves();

    lethalHit();

    assertThat(bench.player.effect(BrewTestKit.REGENERATION)).isEqualTo(EffectInstance.of(BrewTestKit.REGENERATION, 1800, 0));
  }

  @Test
  void aHitTheGuardDidNotStopDrinksNothing() {
    bench.ability("brewing", "chronos", AbilitySlot.THIRD, 3);
    bench.player.inventory().setItem(3, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "regeneration"));

    lethalHit();

    assertThat(bench.player.effect(BrewTestKit.REGENERATION)).isNull();
  }

  private void guardSaves() {
    bench.adapt.bus().register(this, EntityDamageEvent.class, EventPriority.HIGHEST, (EntityDamageEvent e) -> {
      e.setCancelled(true);
      ChronosHourglassGuard.DEATH_SAVE.activate(bench.player, System.currentTimeMillis(), 60_000L);
    });
  }

  private void lethalHit() {
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 100D,
        FinalDamage.IDENTITY));
  }
}
