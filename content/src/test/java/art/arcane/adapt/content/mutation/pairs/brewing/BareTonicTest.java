package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.value.Rgb;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Unarmed, third ability: Bare Tonic stretches a brew you drink soon after a bare-hand hit. */
class BareTonicTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillUnarmed.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void punch(ItemRef hand) {
    punch(hand, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));
  }

  private void punch(ItemRef hand, FakeLiving target) {
    bench.player.holding(hand);
    bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY, (double base) -> base));
    bench.player.holding(FakeItem.empty());
  }

  private PlayerItemConsumeEvent drinkSwiftness() {
    return BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
  }

  @Test
  void drinkingThreeSecondsAfterABareHandHitStretchesYourBrewByThirtyFivePercent() {
    bench.ability("brewing", "unarmed", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "unarmed", AbilitySlot.THIRD, BareTonic.class);
    punch(FakeItem.empty());
    bench.advance(60);

    PlayerItemConsumeEvent drink = drinkSwiftness();

    assertThat(Brews.effects(drink.item())).contains(EffectInstance.of(BrewTestKit.SPEED, 4860, 0));
  }

  @Test
  void theTopLevelDoublesDuration() {
    bench.ability("brewing", "unarmed", AbilitySlot.THIRD, 3);
    punch(FakeItem.empty());

    PlayerItemConsumeEvent drink = drinkSwiftness();

    assertThat(Brews.effects(drink.item())).contains(EffectInstance.of(BrewTestKit.SPEED, 7200, 0));
  }

  @Test
  void fullArmorNoLongerKeepsTheBrewAsItIs() {
    bench.ability("brewing", "unarmed", AbilitySlot.THIRD, 3);
    for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
      bench.player.inventory().setArmor(slot, FakeItem.of("iron_helmet"));
    }
    punch(FakeItem.empty());

    PlayerItemConsumeEvent drink = drinkSwiftness();

    assertThat(Brews.effects(drink.item())).contains(EffectInstance.of(BrewTestKit.SPEED, 7200, 0));
  }

  @Test
  void drinkingTenSecondsAfterTheLastBareHandHitKeepsTheBrewAsItIs() {
    bench.ability("brewing", "unarmed", AbilitySlot.THIRD, 3);
    punch(FakeItem.empty());
    bench.advance(200);

    PlayerItemConsumeEvent drink = drinkSwiftness();

    assertThat(drink.item().potionContents().orElseThrow().customEffects()).isEmpty();
  }

  @Test
  void drinkingWithNoHitAtAllKeepsTheBrewAsItIs() {
    bench.ability("brewing", "unarmed", AbilitySlot.THIRD, 3);

    PlayerItemConsumeEvent drink = drinkSwiftness();

    assertThat(drink.item().potionContents().orElseThrow().customEffects()).isEmpty();
  }

  @Test
  void aHitWithASwordInHandOpensNoWindow() {
    bench.ability("brewing", "unarmed", AbilitySlot.THIRD, 3);
    punch(FakeItem.of("iron_sword"));

    PlayerItemConsumeEvent drink = drinkSwiftness();

    assertThat(drink.item().potionContents().orElseThrow().customEffects()).isEmpty();
  }

  @Test
  void punchingAnArmorStandOpensNoWindow() {
    bench.ability("brewing", "unarmed", AbilitySlot.THIRD, 3);
    FakeLiving stand = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    stand.trait(EntityTrait.ARMOR_STAND);
    punch(FakeItem.empty(), stand);

    PlayerItemConsumeEvent drink = drinkSwiftness();

    assertThat(drink.item().potionContents().orElseThrow().customEffects()).isEmpty();
  }

  @Test
  void punchingACowOpensNoWindow() {
    bench.ability("brewing", "unarmed", AbilitySlot.THIRD, 3);
    FakeLiving cow = bench.world.add(new FakeLiving(Id.minecraft("cow"),
        new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D)));
    punch(FakeItem.empty(), cow);

    PlayerItemConsumeEvent drink = drinkSwiftness();

    assertThat(drink.item().potionContents().orElseThrow().customEffects()).isEmpty();
  }

  @Test
  void someoneElsesPotionKeepsItsLength() {
    bench.ability("brewing", "unarmed", AbilitySlot.THIRD, 3);
    punch(FakeItem.empty());
    ItemRef theirs = Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness"));
    Brews.stamp(theirs, UUID.randomUUID());

    PlayerItemConsumeEvent drink = BrewTestKit.drink(bench, theirs);

    assertThat(drink.item().potionContents().orElseThrow().customEffects()).isEmpty();
  }

  @Test
  void theStretchedDrinkSendsItsColourAndTheFreeHand() {
    bench.ability("brewing", "unarmed", AbilitySlot.THIRD, 1);
    punch(FakeItem.empty());
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.FIST_BADGE);

    drinkSwiftness();

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().entity()).isSameAs(bench.player);
    assertThat(cues.getFirst().args().text("free", "")).isEqualTo("off");
    assertThat(cues.getFirst().args().color("color", null)).isEqualTo(Rgb.of(0x33EBFF));
    assertThat(cues.getFirst().args().vector("direction", null)).isNotNull();
  }
}
