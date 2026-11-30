package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneFishersFantasy;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Seaborne, third ability: Net Maker adds bonus catches for Masterwork rods. */
class NetMakerTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillSeaborne.class, "seaborne");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aMasterworkRodLandsABonusCatch() {
    NetMaker maker = craft.ability(AbilitySlot.THIRD, 1, NetMaker.class);
    maker.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    maker.getConfig().bonusXp = 77;
    craft.learn("seaborne", "seaborne/fishers_fantasy", 1, SeaborneFishersFantasy.class);

    fish(Forging.mark(FakeItem.tool("fishing_rod", 64), 20));

    assertThat(craft.bench.world.experience()).contains(77);
  }

  @Test
  void withoutFishersFantasyNoBonusLands() {
    NetMaker maker = craft.ability(AbilitySlot.THIRD, 1, NetMaker.class);
    maker.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    fish(Forging.mark(FakeItem.tool("fishing_rod", 64), 20));

    assertThat(craft.bench.world.experience()).isEmpty();
  }

  @Test
  void anUnmarkedRodLandsNoBonus() {
    NetMaker maker = craft.ability(AbilitySlot.THIRD, 3, NetMaker.class);
    maker.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    maker.getConfig().bonusXp = 77;
    craft.learn("seaborne", "seaborne/fishers_fantasy", 1, SeaborneFishersFantasy.class);

    fish(FakeItem.tool("fishing_rod", 64));

    assertThat(craft.bench.world.experience()).doesNotContain(77);
  }

  private void fish(ItemRef rod) {
    craft.bench.player.holding(rod);
    FakeProjectile hook = new FakeProjectile(Id.minecraft("fishing_bobber"), new Loc(craft.bench.world, 0.5D, 61D, 3D));
    craft.bench.adapt.post(new PlayerFishEvent(craft.bench.player, null, hook, PlayerFishEvent.State.CAUGHT_FISH, 1));
  }
}
