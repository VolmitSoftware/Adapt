package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Chronos, first ability: Clockwork Double repeats your blows with your other crafted weapon. */
class ClockworkDoubleTest {
  private static final Id ARMOR_STAND = Id.minecraft("armor_stand");
  private static final int ECHO_DELAY = 5;
  private static final int BOTTLE_SLOT = 8;
  /** Chronos' own Temporal Echo also strikes a 6 damage hit again for 45 percent. */
  private static final double TEMPORAL_ECHO = 6D * 0.45D;

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void theDoubleEchoesWithTheBestOtherCraftedWeaponAtTheFirstLevel() {
    ClockworkDouble ability = learn(1);
    hotbar(2, marked("iron_axe"));
    hotbar(3, marked("diamond_sword"));
    hotbar(4, FakeItem.tool("netherite_sword", 2031));
    bottle(60D);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2.5D);

    windUp();
    craft.bench.kit.hit(craft.bench.player, zombie, 6D, false);
    craft.bench.advance(ECHO_DELAY + 1);

    assertThat(ability.secondWeapon(craft.bench.player).type()).isEqualTo(Id.minecraft("iron_axe"));
    assertThat(zombie.damageTaken()).isCloseTo(9D * 0.45D + TEMPORAL_ECHO, within(1.0E-6D));
    assertThat(ChronoTimeBottle.getStoredSeconds(craft.bench.player.inventory().item(BOTTLE_SLOT)))
        .isCloseTo(40D, within(1.0E-6D));
  }

  @Test
  void theTopLevelEchoesHarder() {
    learn(3);
    hotbar(2, marked("iron_axe"));
    bottle(60D);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2.5D);

    windUp();
    craft.bench.kit.hit(craft.bench.player, zombie, 6D, false);
    craft.bench.advance(ECHO_DELAY + 1);

    assertThat(zombie.damageTaken()).isCloseTo(9D * 0.75D + TEMPORAL_ECHO, within(1.0E-6D));
  }

  @Test
  void theEchoCarriesTheWeaponsVanillaEnchantments() {
    learn(1);
    ItemRef sword = marked("diamond_sword");
    sword.setEnchantment(Id.minecraft("sharpness"), 2);
    sword.setEnchantment(Id.minecraft("fire_aspect"), 1);
    hotbar(2, sword);
    bottle(60D);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2.5D);

    windUp();
    craft.bench.kit.hit(craft.bench.player, zombie, 6D, false);
    craft.bench.advance(ECHO_DELAY + 1);

    assertThat(zombie.damageTaken()).isCloseTo((7D + 1.5D) * 0.45D + TEMPORAL_ECHO, within(1.0E-6D));
    assertThat(zombie.fireTicks()).isEqualTo(80);
  }

  @Test
  void anEchoIsNeverEchoedAgain() {
    ClockworkDouble ability = learn(3);
    hotbar(2, marked("iron_axe"));
    bottle(60D);
    AbilityHitLiving zombie = craft.bench.world.add(new AbilityHitLiving(craft.bench.adapt, ability, Id.minecraft("zombie"),
        new Loc(craft.bench.world, 0.5D, 61D, 2.5D)));
    zombie.trait(EntityTrait.ENEMY);

    windUp();
    craft.bench.kit.hit(craft.bench.player, zombie, 6D, false);
    craft.bench.advance(ECHO_DELAY * 4);

    assertThat(zombie.damageTaken()).isCloseTo(9D * 0.75D + TEMPORAL_ECHO, within(1.0E-6D));
    assertThat(zombie.meleeHits()).isZero();
  }

  @Test
  void bareFistsEchoForOneAndPlayersTakeHalf() {
    ClockworkDouble ability = learn(3);
    FakePlayer other = craft.bench.platform.player("Other", 0.5D, 61D, 2.5D);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2.5D);

    assertThat(ability.echoDamage(null, zombie, 3)).isCloseTo(1D, within(1.0E-6D));
    assertThat(ability.echoDamage(marked("iron_axe"), other, 3)).isCloseTo(9D * 0.75D * 0.5D, within(1.0E-6D));
  }

  @Test
  void healthGrowsWithWornMasterworkPointsUpToForty() {
    ClockworkDouble ability = learn(1);
    assertThat(ability.health(craft.bench.player)).isCloseTo(20D, within(1.0E-6D));

    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, Forging.mark(FakeItem.tool("iron_chestplate", 240), 100));
    assertThat(ability.health(craft.bench.player)).isCloseTo(25D, within(1.0E-6D));

    craft.bench.player.inventory().setArmor(EquipmentSlot.LEGS, Forging.mark(FakeItem.tool("iron_leggings", 225), 1000));
    assertThat(ability.health(craft.bench.player)).isCloseTo(40D, within(1.0E-6D));
  }

  @Test
  void mobsTurnOnTheDoubleAndBreakingItDropsNothing() {
    learn(1);
    bottle(60D);
    FakeMob zombie = FakeMob.at(craft.bench.world, Id.minecraft("zombie"), 0.5D, 61D, 4.5D);
    zombie.trait(EntityTrait.ENEMY);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.CLOCKWORK_DOUBLE);

    windUp();
    craft.bench.advance(1);
    EntityRef body = body();

    assertThat(zombie.target()).isNotNull();
    assertThat(zombie.target().uuid()).isEqualTo(body.uuid());
    craft.bench.adapt.post(new EntityDamageByEntityEvent(body, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 25D, false, FinalDamage.IDENTITY));
    assertThat(body.isValid()).isFalse();
    assertThat(craft.bench.world.items()).isEmpty();
    assertThat(cues).anyMatch((AdaptEffectEvent cue) -> cue.args() != null && "wind".equals(cue.args().text("kind", "")));
  }

  @Test
  void theCooldownHoldsTheNextWindUpAndAnEmptyBottleWindsNothing() {
    learn(1);
    bottle(10D);

    windUp();
    assertThat(bodies()).isZero();

    bottle(60D);
    windUp();
    windUp();
    assertThat(bodies()).isEqualTo(1);
    assertThat(ChronoTimeBottle.getStoredSeconds(craft.bench.player.inventory().item(BOTTLE_SLOT)))
        .isCloseTo(40D, within(1.0E-6D));
  }

  @Test
  void hitsFarFromTheDoubleAreNotEchoed() {
    learn(3);
    hotbar(2, marked("iron_axe"));
    bottle(60D);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 12.5D);

    windUp();
    craft.bench.kit.hit(craft.bench.player, zombie, 6D, false);
    craft.bench.advance(ECHO_DELAY + 1);

    assertThat(zombie.damageTaken()).isZero();
  }

  private ClockworkDouble learn(int level) {
    return craft.ability(AbilitySlot.FIRST, level, ClockworkDouble.class);
  }

  private void windUp() {
    ItemRef clock = FakeItem.of("clock");
    craft.bench.player.holding(clock);
    craft.bench.player.setSneaking(true);
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        clock, null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private ItemRef marked(String type) {
    ItemRef item = FakeItem.tool(type, 250);
    Forging.stamp(item, craft.bench.player);
    return item;
  }

  private void hotbar(int slot, ItemRef item) {
    craft.bench.player.inventory().setItem(slot, item);
  }

  private void bottle(double seconds) {
    hotbar(BOTTLE_SLOT, ChronoTimeBottle.withStoredSeconds(seconds));
  }

  private EntityRef body() {
    return craft.bench.world.entities().stream().filter((EntityRef entity) -> ARMOR_STAND.equals(entity.type()))
        .findFirst().orElseThrow();
  }

  private long bodies() {
    return craft.bench.world.entities().stream().filter((EntityRef entity) -> ARMOR_STAND.equals(entity.type())
        && entity.isValid()).count();
  }
}
