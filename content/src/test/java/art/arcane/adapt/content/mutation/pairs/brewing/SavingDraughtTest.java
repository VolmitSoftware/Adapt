package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Taming, third ability: Saving Draught uses a healing brew on a pet Last Breath saves. */
class SavingDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillTaming.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aSavedPetIsHealedFromAHealingBrewInYourInventory() {
    bench.ability("brewing", "taming", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "taming", AbilitySlot.THIRD, SavingDraught.class);
    FakeLiving wolf = BrewTestKit.pet(bench, 2.5D);
    bench.player.inventory().setItem(4, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "healing"));

    saved(wolf);

    assertThat(wolf.health()).isEqualTo(5D);
    assertThat(bench.player.inventory().item(4).type()).isEqualTo(Id.minecraft("glass_bottle"));
  }

  @Test
  void theTopLevelHealsTwelveButOnlyOncePerPetInAMinute() {
    bench.ability("brewing", "taming", AbilitySlot.THIRD, 3);
    FakeLiving wolf = BrewTestKit.pet(bench, 2.5D);
    bench.player.inventory().setItem(4, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "healing"));
    bench.player.inventory().setItem(5, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "healing"));

    saved(wolf);
    saved(wolf);

    assertThat(wolf.health()).isEqualTo(1D);
    assertThat(bench.player.inventory().item(5).type()).isEqualTo(Id.minecraft("potion"));
  }

  @Test
  void aHealingPotionSomeoneElseBrewedIsKept() {
    bench.ability("brewing", "taming", AbilitySlot.THIRD, 3);
    FakeLiving wolf = BrewTestKit.pet(bench, 2.5D);
    bench.player.inventory().setItem(4, Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("healing")));

    saved(wolf);

    assertThat(wolf.health()).isEqualTo(1D);
  }

  private void saved(FakeLiving wolf) {
    wolf.setHealth(1D);
    EntityDamageEvent hit = new EntityDamageEvent(wolf, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 0D,
        FinalDamage.IDENTITY);
    hit.setCancelled(true);
    bench.adapt.post(hit);
  }
}
