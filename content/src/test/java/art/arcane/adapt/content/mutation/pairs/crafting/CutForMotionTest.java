package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.AgilitySlipstreamSlide;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Agility, first ability: Cut for Motion dodges a hit that lands just after an agility move. */
class CutForMotionTest {
  private static final DataKey<Integer> RESERVE = DataKey.adapt("masterwork_reserve", DataCodecs.INT);

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aSwordHitJustAfterAnAirDashMissesAndWearsTheArmor() {
    CutForMotion cut = learn(1);
    wearOwnChest(0);

    dash();
    EntityDamageEvent hit = melee();

    assertThat(hit.isCancelled()).isTrue();
    assertThat(craft.bench.player.inventory().armor(EquipmentSlot.CHEST).damage()).isEqualTo(8);
    assertThat(craft.bench.player.velocity().x()).isNotZero();
    assertThat(craft.bench.ready(cut)).isFalse();
  }

  @Test
  void theTopLevelWearsLessPerDodge() {
    learn(3);
    wearOwnChest(0);

    dash();

    assertThat(melee().isCancelled()).isTrue();
    assertThat(craft.bench.player.inventory().armor(EquipmentSlot.CHEST).damage()).isEqualTo(4);
  }

  @Test
  void theWearComesOffTheMasterworkBonusFirst() {
    learn(1);
    wearOwnChest(10);

    dash();
    melee();

    ItemRef worn = craft.bench.player.inventory().armor(EquipmentSlot.CHEST);
    assertThat(worn.data().get(RESERVE)).isEqualTo(2);
    assertThat(worn.damage()).isZero();
  }

  @Test
  void aHitJustAfterASlideStartsMisses() {
    learn(1);
    craft.learn("agility", "agility/slipstream_slide", 1, AgilitySlipstreamSlide.class);
    wearOwnChest(0);
    craft.bench.player.setSprinting(true);
    craft.bench.player.setOnGround(true);
    Loc from = craft.bench.player.location();
    Loc to = from.add(0D, 0D, 0.3D);
    craft.bench.player.moveTo(to);
    craft.bench.adapt.post(new PlayerMoveEvent(craft.bench.player, from, to));

    craft.bench.adapt.post(new PlayerToggleSneakEvent(craft.bench.player, true));
    craft.bench.advance(1);

    assertThat(AgilityMoves.lastMove(craft.bench.player).kind()).isEqualTo(AgilityMoves.MoveKind.SLIDE);
    assertThat(melee().isCancelled()).isTrue();
  }

  @Test
  void aMoveTheServerNeverSawOpensNoWindow() {
    learn(3);
    wearOwnChest(0);
    craft.bench.player.setSprinting(true);
    craft.bench.player.setOnGround(false);
    craft.bench.player.setVelocity(new Vec3(1D, 0.4D, 0D));

    assertThat(melee().isCancelled()).isFalse();
  }

  @Test
  void projectilesAndExplosionsAreDodgedToo() {
    learn(3);
    wearOwnChest(0);
    FakeLiving skeleton = new FakeLiving(Id.minecraft("skeleton"), new Loc(craft.bench.world, 0.5D, 61D, 8.5D));

    dash();
    EntityDamageByEntityEvent shot = craft.bench.adapt.post(new EntityDamageByEntityEvent(craft.bench.player, skeleton,
        skeleton, DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));

    assertThat(shot.isCancelled()).isTrue();
  }

  @Test
  void aHitWithNoMoveBeforeItLands() {
    learn(3);
    wearOwnChest(0);

    assertThat(melee().isCancelled()).isFalse();
  }

  @Test
  void aHitAfterTheWindowLands() throws InterruptedException {
    CutForMotion cut = learn(1);
    cut.getConfig().windowMillisByLevel = new long[]{5L, 5L, 5L};
    wearOwnChest(0);

    dash();
    Thread.sleep(30L);

    assertThat(melee().isCancelled()).isFalse();
  }

  @Test
  void armorSomeoneElseMadeDodgesNothing() {
    learn(3);
    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240));

    dash();

    assertThat(melee().isCancelled()).isFalse();
  }

  @Test
  void theCooldownLetsTheNextHitLand() {
    learn(3);
    wearOwnChest(0);

    dash();

    assertThat(melee().isCancelled()).isTrue();
    assertThat(melee().isCancelled()).isFalse();
  }

  @Test
  void fallAndPoisonAreNeverDodged() {
    learn(3);
    wearOwnChest(0);

    dash();

    assertThat(craft.bench.adapt.post(new EntityDamageEvent(craft.bench.player, DamageCause.FALL, Id.minecraft("fall"),
        4D, FinalDamage.IDENTITY)).isCancelled()).isFalse();
    assertThat(craft.bench.adapt.post(new EntityDamageEvent(craft.bench.player, DamageCause.POISON,
        Id.minecraft("magic"), 1D, FinalDamage.IDENTITY)).isCancelled()).isFalse();
  }

  @Test
  void theStatsAreTheWindowTheWearAndTheCooldown() {
    CutForMotion cut = learn(1);
    StatLines stats = new StatLines();

    cut.addSignatureStats(1, stats);

    assertThat(stats.lines()).hasSize(3);
  }

  private CutForMotion learn(int level) {
    CutForMotion cut = craft.ability(AbilitySlot.FIRST, level, CutForMotion.class);
    craft.learn("agility", "agility/air_dash", 1, AgilityAirDash.class);
    return cut;
  }

  private ItemRef wearOwnChest(int reserve) {
    ItemRef chest = FakeItem.tool("iron_chestplate", 240);
    Forging.stamp(chest, craft.bench.player);
    if (reserve > 0) {
      chest.data().set(RESERVE, reserve);
    }
    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, chest);
    return chest;
  }

  /** A real Skyrunner air dash: a sprint jump off the ground, then a left click in the air. */
  private void dash() {
    craft.bench.player.setSprinting(true);
    craft.bench.player.setOnGround(true);
    move();
    craft.bench.player.setOnGround(false);
    move();
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private EntityDamageByEntityEvent melee() {
    FakeLiving vindicator = new FakeLiving(Id.minecraft("vindicator"), new Loc(craft.bench.world, 0.5D, 61D, 2.5D));
    return craft.bench.adapt.post(new EntityDamageByEntityEvent(craft.bench.player, vindicator, vindicator,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY));
  }

  private void move() {
    Loc at = craft.bench.player.location();
    craft.bench.adapt.post(new PlayerMoveEvent(craft.bench.player, at, at));
  }
}
