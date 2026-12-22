package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Enchanting, first ability: Torn Folio spends a hotbar book as a rune circle on the ground. */
class TornFolioTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id RESISTANCE = Id.minecraft("resistance");

  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving struck;
  private final List<FakeLiving> mobs = new ArrayList<>();

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "enchanting", SkillEnchanting.class);
    k.holdMace();
    struck = zombie(1.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    for (FakeLiving mob : mobs) {
      Roots.release(mob);
    }
    k.close();
  }

  @Test
  void aSmashSpendsTheLeftmostBookAndLeavesTheOthers() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    book(3, 2, "thorns", 1);
    book(1, 2, "sharpness", 2);

    k.smash(struck, 4F);

    assertThat(k.bench.player.inventory().item(1).amount()).isEqualTo(1);
    assertThat(k.bench.player.inventory().item(3).amount()).isEqualTo(2);
  }

  @Test
  void aBookIsSpentOncePerCooldown() {
    TornFolio ability = k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    book(1, 5, "sharpness", 1);

    k.smash(struck, 4F);
    k.smash(struck, 4F);

    assertThat(k.bench.ready(ability)).isFalse();
    assertThat(k.bench.player.inventory().item(1).amount()).isEqualTo(4);
    assertThat(ability.cooldownMillis(1)).isEqualTo(10_000L);
    assertThat(ability.cooldownMillis(2)).isEqualTo(8_000L);
    assertThat(ability.cooldownMillis(3)).isEqualTo(6_000L);
  }

  @Test
  void aSmashWithoutABookMakesNoCircleAndKeepsTheCooldownFree() {
    TornFolio ability = k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    FakeLiving near = zombie(3.5D, 0.5D);

    k.smash(struck, 4F);
    book(1, 1, "fire_aspect", 1);
    k.bench.advance(21);

    assertThat(near.fireTicks()).isZero();
    assertThat(k.bench.ready(ability)).isTrue();
  }

  @Test
  void aPlainBookWithNoEnchantmentIsNotSpent() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    k.bench.player.inventory().setItem(1, FakeItem.of("enchanted_book"));

    k.smash(struck, 4F);

    assertThat(k.bench.player.inventory().item(1).isEmpty()).isFalse();
  }

  @Test
  void theHighestLevelEnchantmentOfTheBookPicksTheEffect() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    FakeLiving near = zombie(3.5D, 0.5D);
    k.bench.player.inventory().setItem(1, FakeItem.of("enchanted_book"));
    k.bench.player.inventory().item(1).setStoredEnchantment(Id.minecraft("sharpness"), 1);
    k.bench.player.inventory().item(1).setStoredEnchantment(Id.minecraft("fire_aspect"), 2);

    k.smash(struck, 4F);
    k.bench.advance(21);

    assertThat(near.fireTicks()).isPositive();
    assertThat(damageThrough(near, 10D)).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aDamageBookMakesFoesInsideTakeMoreFromEverySource() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    FakeLiving near = zombie(3.5D, 0.5D);
    FakeLiving far = zombie(8.5D, 0.5D);
    book(1, 1, "sharpness", 3);

    k.smash(struck, 4F);

    assertThat(damageThrough(near, 10D)).isCloseTo(12.4D, within(1.0E-9D));
    assertThat(damageThrough(far, 10D)).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aProtectionBookGivesTheOwnerResistanceAndAStrongBookTheSecondLevel() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    book(1, 1, "protection", 4);

    k.smash(struck, 4F);
    k.bench.advance(11);

    assertThat(k.bench.player.effect(RESISTANCE)).isNotNull();
    assertThat(k.bench.player.effect(RESISTANCE).amplifier()).isEqualTo(1);
    assertThat(struck.hasEffect(RESISTANCE)).isFalse();
  }

  @Test
  void aWeakerProtectionBookGivesResistanceOne() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    book(1, 1, "blast_protection", 2);

    k.smash(struck, 4F);
    k.bench.advance(11);

    assertThat(k.bench.player.effect(RESISTANCE).amplifier()).isZero();
  }

  @Test
  void aFireBookSetsFoesInsideAlight() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    FakeLiving near = zombie(3.5D, 0.5D);
    FakeLiving far = zombie(8.5D, 0.5D);
    book(1, 1, "flame", 1);

    k.smash(struck, 4F);
    k.bench.advance(21);

    assertThat(near.fireTicks()).isPositive();
    assertThat(far.fireTicks()).isZero();
  }

  @Test
  void aKnockbackBookPushesFoesOutward() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    FakeLiving near = zombie(3.0D, 0.5D);
    book(1, 1, "punch", 1);

    k.smash(struck, 4F);
    k.bench.advance(21);

    assertThat(near.velocity().x()).isPositive();
  }

  @Test
  void aFrostBookSlowsFoesAndPlayersLessSo() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    FakePlayer rival = rival();
    book(1, 1, "frost_walker", 2);

    k.smash(struck, 4F);
    k.bench.advance(11);

    assertThat(struck.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(rival.effect(SLOWNESS).amplifier()).isZero();
  }

  @Test
  void aThornsBookReturnsTheBookLevelToFoesThatHitYouInside() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    FakeLiving near = zombie(3.5D, 0.5D);
    book(1, 1, "thorns", 3);
    k.smash(struck, 4F);

    k.bench.adapt.post(new EntityDamageByEntityEvent(k.bench.player, near, near, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
    k.bench.advance(2);

    assertThat(near.damageTaken()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void aLootingBookMakesNaturalKillsInsideDropAsLootingThree() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    book(1, 1, "fortune", 2);
    k.smash(struck, 4F);

    EntityDeathEvent died = die(struck);

    assertThat(died.lootingLevel()).isEqualTo(3);
  }

  @Test
  void aSpawnerCreatureDropsNoExtraLoot() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    book(1, 1, "looting", 3);
    MobOrigin.record(struck, CreatureSpawnEvent.Reason.SPAWNER);
    k.smash(struck, 4F);

    EntityDeathEvent died = die(struck);

    assertThat(died.lootingLevel()).isEqualTo(-1);
  }

  @Test
  void aCurseBookRootsCreaturesThatEnterAndNeverPlayers() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    FakePlayer rival = rival();
    book(1, 1, "binding_curse", 1);

    k.smash(struck, 4F);
    k.bench.advance(11);

    assertThat(Roots.rooted(struck)).isTrue();
    assertThat(Roots.rooted(rival)).isFalse();
    assertThat(rival.effect(SLOWNESS).amplifier()).isZero();
  }

  @Test
  void anyOtherBookWeakensFoesInside() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    book(1, 1, "mending", 1);

    k.smash(struck, 4F);
    k.bench.advance(11);

    assertThat(struck.hasEffect(WEAKNESS)).isTrue();
  }

  @Test
  void playersTakeHalfTheVulnerability() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    FakePlayer rival = rival();
    book(1, 1, "smite", 5);

    k.smash(struck, 4F);

    assertThat(damageThrough(rival, 10D)).isCloseTo(12D, within(1.0E-9D));
    assertThat(damageThrough(struck, 10D)).isCloseTo(14D, within(1.0E-9D));
  }

  @Test
  void aHigherLevelDrawsAWiderCircle() {
    k.learn(AbilitySlot.FIRST, 3, TornFolio.class);
    FakeLiving wide = zombie(5.5D, 0.5D);
    book(1, 1, "sharpness", 1);

    k.smash(struck, 4F);

    assertThat(damageThrough(wide, 10D)).isCloseTo(10.8D, within(1.0E-9D));
  }

  @Test
  void aLevelOneCircleDoesNotReachFourBlocks() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    FakeLiving wide = zombie(5.5D, 0.5D);
    book(1, 1, "sharpness", 1);

    k.smash(struck, 4F);

    assertThat(damageThrough(wide, 10D)).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aNewCircleReplacesTheOldOne() {
    FakeLiving near = zombie(3.5D, 0.5D);
    book(1, 1, "sharpness", 3);
    TornFolio ability = k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    k.smash(struck, 4F);
    book(2, 1, "fire_aspect", 1);

    again(ability);

    assertThat(damageThrough(near, 10D)).isCloseTo(10D, within(1.0E-9D));
    k.bench.advance(21);
    assertThat(near.fireTicks()).isPositive();
  }

  @Test
  void theCircleEndsWhenItsTimeIsUp() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    FakeLiving near = zombie(3.5D, 0.5D);
    book(1, 1, "sharpness", 3);
    k.smash(struck, 4F);

    k.bench.advance(85);

    assertThat(damageThrough(near, 10D)).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aRunningSpearHitSpendsABookToo() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    k.holdSpear();
    book(1, 1, "sharpness", 2);
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.3D, 0D, 0D)));

    k.bench.kit.hit(k.bench.player, struck, 8D, false);

    assertThat(k.bench.player.inventory().item(1).isEmpty()).isTrue();
  }

  @Test
  void aStandingSpearHitDoesNotTearABook() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    k.holdSpear();
    book(1, 1, "sharpness", 2);

    k.bench.kit.hit(k.bench.player, struck, 8D, false);

    assertThat(k.bench.player.inventory().item(1).isEmpty()).isFalse();
  }

  @Test
  void onSpigotTheSmashIsReadFromTheMaceSmashHit() {
    k.learn(AbilitySlot.FIRST, 1, TornFolio.class);
    book(1, 1, "sharpness", 1);

    try (MockedStatic<AdaptApi> api = k.bukkit()) {
      k.smash(struck, 4F);
      assertThat(k.bench.player.inventory().item(1).isEmpty()).isFalse();
      k.bench.adapt.post(k.damage(struck, "mace_smash", 20D));
    }

    assertThat(k.bench.player.inventory().item(1).isEmpty()).isTrue();
  }

  /** Runs the ability again past its cooldown, which counts real time. */
  private void again(TornFolio ability) {
    MutationAdaptation held = k.bench.kit.adaptation("kinetics", "enchanting", AbilitySlot.FIRST);
    ability.run(new BlockUse(k.bench.player, held, ability.getSlot(), 1, struck, null));
  }

  private void book(int slot, int amount, String enchantment, int level) {
    ItemRef book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft(enchantment), level);
    book.setAmount(amount);
    k.bench.player.inventory().setItem(slot, book);
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving mob = k.zombie(x, z);
    mobs.add(mob);
    return mob;
  }

  private FakePlayer rival() {
    return k.bench.world.add(new FakePlayer("Rival", new Loc(k.bench.world, 2.5D, SignatureBench.Y, 0.5D)));
  }

  private double damageThrough(FakeLiving victim, double amount) {
    return k.bench.adapt.post(new EntityDamageEvent(victim, DamageCause.ENTITY_ATTACK, Id.minecraft("generic"), amount,
        FinalDamage.IDENTITY)).damage();
  }

  private EntityDeathEvent die(FakeLiving victim) {
    EntityDeathEvent event = new EntityDeathEvent(victim, k.bench.player, k.bench.player, k.bench.player,
        DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0);
    event.setLootRoller((int level) -> List.of(FakeItem.of("bone")));
    return k.bench.adapt.post(event);
  }
}
