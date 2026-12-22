package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Stealth, second ability: Hidden Study pours the experience of mobs you open on unseen into a book. */
class HiddenStudyTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final float FACING_AWAY = -90F;
  private static final float FACING_YOU = 90F;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillStealth.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSneakKillOnAnUnawareZombieChargesTheOffHandBookAtTheFirstLevel() {
    learn(1);
    assertThat(bench.handler("enchanting", "stealth", AbilitySlot.SECOND, HiddenStudy.class)).isNotNull();
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
    bench.player.setSneaking(true);

    assassinate(30);
    assertThat(offHandLevel()).isEqualTo(1);
    assassinate(30);

    assertThat(offHandLevel()).isEqualTo(2);
  }

  @Test
  void noShadowmeldIsNeeded() {
    learn(3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
    bench.player.setSneaking(true);

    assassinate(30);

    assertThat(offHandLevel()).isEqualTo(2);
  }

  @Test
  void theTopLevelChargesFourTimesTheExperience() {
    learn(3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
    bench.player.setSneaking(true);

    assassinate(29);
    assertThat(offHandLevel()).isEqualTo(1);
    assassinate(1);

    assertThat(offHandLevel()).isEqualTo(2);
  }

  @Test
  void aKillOnAMobThatSawYouChargesNothing() {
    learn(3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
    bench.player.setSneaking(true);
    TestMob zombie = mob(FACING_YOU);

    Moves.hit(bench, bench.player, zombie, 4D);
    Moves.death(bench, zombie, bench.player, 30);

    assertThat(offHandLevel()).isEqualTo(1);
  }

  @Test
  void aStandingKillChargesNothing() {
    learn(3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
    TestMob zombie = mob(FACING_AWAY);

    Moves.hit(bench, bench.player, zombie, 4D);
    Moves.death(bench, zombie, bench.player, 30);

    assertThat(offHandLevel()).isEqualTo(1);
  }

  @Test
  void anArrowFromHidingCounts() {
    learn(3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
    bench.player.setSneaking(true);
    TestMob zombie = mob(FACING_AWAY);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, 2D, 62D, 0.5D, 0F, 0F)));
    arrow.setShooter(bench.player);

    bench.adapt.post(new EntityDamageByEntityEvent(zombie, arrow, bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
    Moves.death(bench, zombie, bench.player, 30);

    assertThat(offHandLevel()).isEqualTo(2);
  }

  @Test
  void aKillAfterTheWindowChargesNothing() {
    learn(3).getConfig().openerWindowMillis = 0L;
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
    bench.player.setSneaking(true);

    assassinate(30);

    assertThat(offHandLevel()).isEqualTo(1);
  }

  @Test
  void aFarmedMobChargesNothing() {
    learn(3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
    bench.player.setSneaking(true);
    TestMob zombie = mob(FACING_AWAY);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    Moves.hit(bench, bench.player, zombie, 4D);
    Moves.death(bench, zombie, bench.player, 30);

    assertThat(offHandLevel()).isEqualTo(1);
  }

  @Test
  void aHotbarBookCharges() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.inventory().setItem(4, Moves.book("sharpness", 1));
    bench.player.setSneaking(true);

    assassinate(30);

    assertThat(level(bench.player.inventory().item(4))).isEqualTo(2);
  }

  @Test
  void aBookOutsideTheHotbarDoesNotCharge() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.inventory().setItem(20, Moves.book("sharpness", 1));
    bench.player.setSneaking(true);

    assassinate(30);

    assertThat(level(bench.player.inventory().item(20))).isEqualTo(1);
  }

  @Test
  void orbPickupsAloneDoNotCharge() {
    learn(3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
    bench.player.setSneaking(true);

    for (int i = 0; i < 10; i++) {
      bench.adapt.post(new PlayerExpChangeEvent(bench.player, 30));
    }

    assertThat(offHandLevel()).isEqualTo(1);
  }

  private HiddenStudy learn(int level) {
    bench.ability("enchanting", "stealth", AbilitySlot.SECOND, level);
    return bench.handler("enchanting", "stealth", AbilitySlot.SECOND, HiddenStudy.class);
  }

  /** A zombie two blocks east, looking toward the player or away. */
  private TestMob mob(float yaw) {
    TestMob mob = bench.world.add(new TestMob(Id.minecraft("zombie"), new Loc(bench.world, 2.5D, 61D, 0.5D, yaw, 0F)));
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    mob.setHealth(20D);
    bench.platform.host().track(mob);
    return mob;
  }

  /** Opens on a zombie looking away and kills it, dropping {@code experience}. */
  private void assassinate(int experience) {
    TestMob zombie = mob(FACING_AWAY);
    Moves.hit(bench, bench.player, zombie, 4D);
    Moves.death(bench, zombie, bench.player, experience);
  }

  private int offHandLevel() {
    return level(bench.player.inventory().offHand());
  }

  private static int level(ItemRef book) {
    return book.storedEnchantments().get(SHARPNESS);
  }
}
