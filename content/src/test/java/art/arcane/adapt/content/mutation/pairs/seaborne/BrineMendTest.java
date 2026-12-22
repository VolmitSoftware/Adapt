package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Enchanting, third ability: Brine Mend repairs Mending gear as Brine Skin heals you. */
class BrineMendTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillEnchanting.class, "enchanting");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void onlyMissingHeartsCountAndBothHandsMendTogether() {
    sea.ability(AbilitySlot.THIRD, 3, BrineMend.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.inWater(false);
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("mending", 1).withDamage(20));
    sea.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336).enchant("mending", 1).withDamage(20));
    sea.bench.player.setHealth(sea.bench.player.maxHealth());
    sea.bench.adapt.post(new EntityRegainHealthEvent(sea.bench.player, 8D, EntityRegainHealthEvent.Reason.MAGIC_REGEN));
    assertThat(sea.bench.player.inventory().mainHand().damage()).isEqualTo(20);
    sea.bench.player.setHealth(sea.bench.player.maxHealth() - 4D);
    sea.bench.adapt.post(new EntityRegainHealthEvent(sea.bench.player, 8D, EntityRegainHealthEvent.Reason.MAGIC_REGEN));
    assertThat(sea.bench.player.inventory().mainHand().damage()).isEqualTo(10);
    assertThat(sea.bench.player.inventory().offHand().damage()).isEqualTo(10);
  }

  @Test
  void aHeartHealedInWaterMendsTheSword() {
    sea.ability(AbilitySlot.THIRD, 1, BrineMend.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.inWater(false);
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("mending", 1).withDamage(10));

    heal();

    assertThat(sea.bench.player.inventory().mainHand().damage()).isEqualTo(9);
  }

  @Test
  void healingOnLandMendsNothing() {
    sea.ability(AbilitySlot.THIRD, 3, BrineMend.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("mending", 1).withDamage(10));

    heal();

    assertThat(sea.bench.player.inventory().mainHand().damage()).isEqualTo(10);
  }

  @Test
  void theBrineDropsGatherOnTheMendedSlot() {
    sea.ability(AbilitySlot.THIRD, 1, BrineMend.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.inWater(false);
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("mending", 1).withDamage(10));

    try (SeaborneCueSpy spy = new SeaborneCueSpy()) {
      heal();

      SeaborneCueSpy.Sent drops = spy.named("brine_drops").getFirst();
      assertThat(drops.entity()).isSameAs(sea.bench.player);
      assertThat(drops.args().text("slot", null)).isEqualTo("MAIN_HAND");
    }
  }

  private void heal() {
    sea.bench.player.setHealth(16D);
    sea.bench.adapt.post(new EntityRegainHealthEvent(sea.bench.player, 2D, EntityRegainHealthEvent.Reason.MAGIC_REGEN));
  }
}
