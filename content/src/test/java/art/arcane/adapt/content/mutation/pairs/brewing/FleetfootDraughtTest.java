package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Agility, first ability: Fleetfoot Draught passes your footwork on with the brew. */
class FleetfootDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillAgility.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aSwiftnessFromYourStandSavesItsDrinkerSprintHunger() {
    bench.ability("brewing", "agility", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "agility", AbilitySlot.FIRST, FleetfootDraught.class);
    ItemRef swiftness = brew("swiftness");

    BrewTestKit.drink(bench, swiftness);
    EntityExhaustionEvent sprint = bench.adapt.post(new EntityExhaustionEvent(bench.player, EntityExhaustionEvent.Reason.SPRINT, 1F));

    assertThat(sprint.exhaustion()).isEqualTo(0.8F);
  }

  @Test
  void aLeapingBrewAtTheSecondLevelHalvesACrouchedLanding() {
    bench.ability("brewing", "agility", AbilitySlot.FIRST, 2);
    BrewTestKit.drink(bench, brew("leaping"));
    bench.player.setSneaking(true);

    EntityDamageEvent fall = bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 8D,
        FinalDamage.IDENTITY));

    assertThat(fall.damage()).isEqualTo(4D);
  }

  @Test
  void aSwiftnessFromAnotherStandCarriesNothing() {
    bench.ability("brewing", "agility", AbilitySlot.FIRST, 3);

    BrewTestKit.drink(bench, Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness")));
    EntityExhaustionEvent sprint = bench.adapt.post(new EntityExhaustionEvent(bench.player, EntityExhaustionEvent.Reason.SPRINT, 1F));

    assertThat(sprint.exhaustion()).isEqualTo(1F);
  }

  private ItemRef brew(String potion) {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, bench.player.uuid());
    List<ItemRef> results = new ArrayList<>(List.of(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft(potion))));
    return bench.adapt.post(new BrewEvent(stand, FakeItem.of("sugar"), List.of(), results, 10, 0)).results().get(0);
  }
}
