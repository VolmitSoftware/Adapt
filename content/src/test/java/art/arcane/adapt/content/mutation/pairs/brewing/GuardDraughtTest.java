package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.upgraded.AlchemistsBandolier;
import art.arcane.adapt.content.adaptation.brewing.upgraded.MasterDistiller;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Blocking, third ability: Guard Draught drinks your helpful brew behind a raised shield. */
class GuardDraughtTest {
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillBlocking.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aSwapWithTheShieldUpDrinksTheBrewOnceTheDrinkTimeIsUp() {
    learn(1);
    bench.player.inventory().setItem(3, brew("swiftness"));

    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isTrue();
    assertThat(bench.player.inventory().item(3).type()).isEqualTo(GLASS_BOTTLE);
    bench.advance(9);
    assertThat(bench.player.effect(BrewTestKit.SPEED)).isNull();
    bench.advance(1);
    assertThat(bench.player.effect(BrewTestKit.SPEED)).isNotNull();
  }

  @Test
  void theShieldStaysRaisedThroughTheDrink() {
    learn(1);
    bench.player.inventory().setItem(0, brew("swiftness"));

    swap();
    bench.advance(10);

    assertThat(bench.player.isBlocking()).isTrue();
    assertThat(bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("shield"));
  }

  @Test
  void theTopLevelDrinkTakesFourTicks() {
    learn(3);
    bench.player.inventory().setItem(0, brew("swiftness"));

    swap();
    bench.advance(3);
    assertThat(bench.player.effect(BrewTestKit.SPEED)).isNull();
    bench.advance(1);

    assertThat(bench.player.effect(BrewTestKit.SPEED)).isNotNull();
  }

  @Test
  void theBandoliersActivePotionIsDrunkBeforeTheHotbar() {
    learn(1);
    bandolier(brew("regeneration"));
    bench.player.inventory().setItem(0, brew("swiftness"));

    swap();
    bench.advance(10);

    assertThat(bench.player.effect(BrewTestKit.REGENERATION)).isNotNull();
    assertThat(bench.player.effect(BrewTestKit.SPEED)).isNull();
    assertThat(bench.player.inventory().item(0).type()).isEqualTo(Potions.Type.REGULAR.material());
    assertThat(AlchemistsBandolier.find(bench.player)).isNull();
  }

  @Test
  void aShieldDisablingAxeMakesYouDrinkAtTheTopLevel() {
    learn(3);
    bench.player.inventory().setItem(0, brew("swiftness"));

    axeHit();
    bench.advance(6);

    assertThat(bench.player.effect(BrewTestKit.SPEED)).isNotNull();
  }

  @Test
  void aShieldDisablingAxeDrinksNothingBelowTheTopLevel() {
    learn(2);
    bench.player.inventory().setItem(0, brew("swiftness"));

    axeHit();
    bench.advance(12);

    assertThat(bench.player.effect(BrewTestKit.SPEED)).isNull();
  }

  @Test
  void aSwapWithTheShieldDownIsAPlainSwap() {
    learn(3);
    bench.player.setBlocking(false);
    bench.player.inventory().setItem(0, brew("swiftness"));

    PlayerSwapHandItemsEvent swap = swap();
    bench.advance(5);

    assertThat(swap.isCancelled()).isFalse();
    assertThat(bench.player.effect(BrewTestKit.SPEED)).isNull();
  }

  @Test
  void aHarmfulOrMixedBrewIsNeverDrunk() {
    learn(3);
    bench.player.inventory().setItem(0, brew("poison"));

    swap();
    bench.advance(5);

    assertThat(bench.player.effect(BrewTestKit.POISON)).isNull();
    assertThat(bench.player.inventory().item(0).type()).isEqualTo(Potions.Type.REGULAR.material());
  }

  @Test
  void theCooldownStopsASecondDrinkAndShortensFromSixSecondsToFour() {
    learn(1);
    GuardDraught draught = bench.handler("brewing", "blocking", AbilitySlot.THIRD, GuardDraught.class);
    bench.player.inventory().setItem(0, brew("swiftness"));
    bench.player.inventory().setItem(1, brew("regeneration"));

    swap();
    swap();
    bench.advance(10);

    assertThat(bench.player.effect(BrewTestKit.REGENERATION)).isNull();
    assertThat(bench.ready(draught)).isFalse();
    assertThat(draught.cooldownMillis(1)).isEqualTo(6_000L);
    assertThat(draught.cooldownMillis(2)).isEqualTo(5_000L);
    assertThat(draught.cooldownMillis(3)).isEqualTo(4_000L);
  }

  @Test
  void theDrinkSendsItsColourAndLength() {
    learn(2);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.GUARD_DRAUGHT);
    bench.player.inventory().setItem(0, brew("swiftness"));

    swap();

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().integer("ticks", 0)).isEqualTo(7);
    assertThat(cues.getFirst().args().text("hand", "")).isEqualTo("off");
  }

  private void learn(int level) {
    bench.ability("brewing", "blocking", AbilitySlot.THIRD, level);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    bench.player.setBlocking(true);
  }

  private ItemRef brew(String potion) {
    return BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, potion);
  }

  private PlayerSwapHandItemsEvent swap() {
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        bench.player.inventory().offHand()));
  }

  private void axeHit() {
    FakeLiving vindicator = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    vindicator.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_axe"));
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, vindicator, vindicator, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY, (double base) -> base));
    bench.player.setCooldown(Id.minecraft("shield"), 100);
  }

  private void bandolier(ItemRef... potions) {
    MasterDistiller distiller = bench.upgrade("brewing", MasterDistiller.class, 1);
    AlchemistsBandolier bandolier = (AlchemistsBandolier) distiller.getTools().getFirst();
    AlchemistsBandolier.Data loaded = new AlchemistsBandolier.Data();
    try {
      Field field = AlchemistsBandolier.Data.class.getDeclaredField("potions");
      field.setAccessible(true);
      field.set(loaded, Base64.getEncoder().encodeToString(AdaptApi.platform().host().items().serializeItems(List.of(potions))));
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
    bench.player.inventory().setItem(5, bandolier.create(loaded));
  }
}
