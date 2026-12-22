package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.item.MaxDurability;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.TemperedAegis;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.ShieldDesign;
import art.arcane.adapt.platform.value.DyeColor;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

/** Blocking leading Crafting, first ability: Shieldwright's tower shield and buckler. */
class ShieldwrightTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "crafting", SkillCrafting.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  private Shieldwright learn(int level) {
    return shield.ability(AbilitySlot.FIRST, level, Shieldwright.class);
  }

  private void relevel(int level) {
    shield.bench.kit.learn("blocking", "crafting", AbilitySlot.FIRST, level);
  }

  private ItemRef craft(Id recipe, ItemRef source, int iron) {
    List<ItemRef> grid = new ArrayList<>();
    grid.add(source);
    for (int i = 0; i < iron; i++) {
      grid.add(new FakeItem(Id.minecraft("iron_ingot"), 1));
    }
    PrepareItemCraftEvent e = shield.bench.adapt.post(new PrepareItemCraftEvent(shield.bench.player, grid, recipe,
        CraftItemEvent.RecipeKind.SHAPELESS, false, FakeItem.tool("shield", 336)));
    return e.result();
  }

  private ItemRef made(Shieldwright ability, String kind) {
    return ability.made(FakeItem.tool("shield", 336), kind);
  }

  private void hold(ItemRef item) {
    shield.bench.player.inventory().setOffHand(item);
    shield.bench.player.setBlocking(true);
  }

  /** A zombie two blocks off at {@code degrees} from the player's facing (south, +z). */
  private FakeLiving zombieAt(double degrees) {
    double radians = Math.toRadians(degrees);
    return shield.zombie(0.5D + Math.sin(radians) * 2D, 0.5D + Math.cos(radians) * 2D);
  }

  @Test
  void theRecipesKeepTheShieldsEnchantmentsBannerAndWear() {
    learn(1);
    FakeItem source = FakeItem.tool("shield", 336).enchant("unbreaking", 3);
    source.setDamage(30);
    source.setShieldDesign(new ShieldDesign(DyeColor.RED, List.of()));

    ItemRef tower = craft(Shieldwright.TOWER_RECIPE, source, 4);
    ItemRef buckler = craft(Shieldwright.BUCKLER_RECIPE, source, 1);

    assertThat(Shieldwright.is(tower, Shieldwright.TOWER)).isTrue();
    assertThat(tower.enchantments()).containsEntry(Id.minecraft("unbreaking"), 3);
    assertThat(tower.shieldDesign().baseColor()).isEqualTo(DyeColor.RED);
    if (MaxDurability.perStack()) {
      assertThat(MaxDurability.of(tower)).isEqualTo(672);
      assertThat(tower.damage()).isEqualTo(60);
    }
    assertThat(Shieldwright.is(buckler, Shieldwright.BUCKLER)).isTrue();
    assertThat(buckler.enchantments()).containsEntry(Id.minecraft("unbreaking"), 3);
    assertThat(buckler.damage()).isEqualTo(30);
  }

  @Test
  void withoutTheAbilityTheRecipesGiveNothing() {
    ItemRef tower = craft(Shieldwright.TOWER_RECIPE, FakeItem.tool("shield", 336), 4);

    assertThat(tower == null || tower.isEmpty()).isTrue();
  }

  @Test
  void aTowerBlocksAZombieFromTheSideButNotFromBehind() {
    Shieldwright ability = learn(1);
    hold(made(ability, Shieldwright.TOWER));

    EntityDamageByEntityEvent side = shield.struck(zombieAt(120D), 6D);
    EntityDamageByEntityEvent behind = shield.struck(zombieAt(175D), 6D);

    assertThat(side.isCancelled()).isTrue();
    assertThat(behind.isCancelled()).isFalse();
  }

  @Test
  void aHigherLevelWidensTheTowerArc() {
    Shieldwright ability = learn(1);
    hold(made(ability, Shieldwright.TOWER));
    assertThat(shield.struck(zombieAt(160D), 6D).isCancelled()).isFalse();

    relevel(3);
    assertThat(shield.struck(zombieAt(160D), 6D).isCancelled()).isTrue();
  }

  @Test
  void aPlayerAtTheSideIsNotBlockedByATower() {
    Shieldwright ability = learn(3);
    hold(made(ability, Shieldwright.TOWER));
    double radians = Math.toRadians(120D);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D + Math.sin(radians) * 2D, SignatureBench.Y,
        0.5D + Math.cos(radians) * 2D);

    assertThat(shield.struck(rival, 6D).isCancelled()).isFalse();
  }

  @Test
  void aRaisedTowerHalvesWalkingSpeed() {
    Shieldwright ability = learn(1);
    FakePlayer player = shield.bench.player;
    double walk = player.attributeValue(Attributes.MOVEMENT_SPEED);
    hold(made(ability, Shieldwright.TOWER));

    ability.pace(player);
    double raised = player.attributeValue(Attributes.MOVEMENT_SPEED);
    player.setBlocking(false);
    ability.pace(player);

    assertThat(raised).isCloseTo(walk * 0.5D, offset(1.0E-6D));
    assertThat(player.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(walk, offset(1.0E-6D));
  }

  @Test
  void aTowerWearsTwiceAsFast() {
    Shieldwright ability = learn(1);
    hold(made(ability, Shieldwright.TOWER));
    PlayerItemDamageEvent wear = shield.bench.adapt.post(new PlayerItemDamageEvent(shield.bench.player,
        shield.bench.player.inventory().offHand(), 3, 3));

    assertThat(wear.damage()).isEqualTo(MaxDurability.perStack() ? 6 : 3);
  }

  @Test
  void anAxeDisableOnATowerOutlastsTemperedAegis() {
    Shieldwright ability = learn(1);
    shield.bench.upgrade("blocking", TemperedAegis.class, 1);
    hold(made(ability, Shieldwright.TOWER));
    FakeLiving brute = shield.zombie(0.5D, 2.5D);
    brute.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_axe", 250));

    shield.struck(brute, 6D);
    shield.bench.player.setCooldown(BlockingShields.SHIELD, 100);
    shield.bench.advance(3);

    assertThat(shield.bench.player.cooldownTicks(BlockingShields.SHIELD)).isEqualTo(100);
  }

  @Test
  void aBucklerWidensTheParryWindowByLevel() {
    Shieldwright ability = learn(2);
    FakePlayer player = shield.bench.player;
    EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(player, shield.zombie(0.5D, 2.5D), null,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY);
    player.inventory().setOffHand(FakeItem.tool("shield", 336));
    assertThat(ability.parryWindowMillis(player, hit)).isEqualTo(ShieldAbility.PARRY_WINDOW_MILLIS);

    player.inventory().setOffHand(made(ability, Shieldwright.BUCKLER));
    assertThat(ability.parryWindowMillis(player, hit)).isEqualTo(750L);
    assertThat(ability.parryWindowMillis(player, hit)).isGreaterThan(700L);
  }

  @Test
  void aLateBucklerParryLandsAtTheTopLevelButNotTheFirst() throws InterruptedException {
    Shieldwright ability = learn(1);
    ItemRef buckler = made(ability, Shieldwright.BUCKLER);
    assertThat(lateParry(buckler).isCancelled()).isFalse();

    relevel(3);
    assertThat(lateParry(buckler).isCancelled()).isTrue();
  }

  private EntityDamageByEntityEvent lateParry(ItemRef buckler) throws InterruptedException {
    shield.bench.player.inventory().setOffHand(buckler);
    shield.bench.player.setBlocking(false);
    shield.raise();
    Thread.sleep(620L);
    return shield.struck(shield.zombie(0.5D, 2.5D), 6D);
  }

  @Test
  void aBucklerParryCostsNoDurability() {
    Shieldwright ability = learn(1);
    hold(made(ability, Shieldwright.BUCKLER));
    shield.raise();
    shield.struck(shield.zombie(0.5D, 2.5D), 6D);

    PlayerItemDamageEvent wear = shield.bench.adapt.post(new PlayerItemDamageEvent(shield.bench.player,
        shield.bench.player.inventory().offHand(), 6, 6));

    assertThat(wear.damage()).isZero();
  }

  @Test
  void anUntimedBucklerBlockLetsFortyPercentThrough() {
    Shieldwright ability = learn(1);
    hold(made(ability, Shieldwright.BUCKLER));
    FakePlayer player = shield.bench.player;
    double before = player.health();

    shield.struck(shield.zombie(0.5D, 2.5D), 10D);
    shield.bench.advance(2);

    assertThat(before - player.health()).isCloseTo(4D, offset(1.0E-6D));
  }

  @Test
  void withoutTheAbilityATowerIsAPlainShield() {
    Shieldwright ability = learn(1);
    ItemRef tower = made(ability, Shieldwright.TOWER);
    relevel(0);
    hold(tower);

    assertThat(shield.struck(zombieAt(120D), 6D).isCancelled()).isFalse();
  }
}
