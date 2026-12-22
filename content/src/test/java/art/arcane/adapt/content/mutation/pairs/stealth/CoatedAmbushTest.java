package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static art.arcane.adapt.content.mutation.pairs.stealth.StealthBrewKit.WEAKNESS;
import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Brewing, first ability: Coated Ambush doses the target and the creatures around it from a carried potion. */
class CoatedAmbushTest {
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");

  @TempDir
  Path data;

  private SignatureBench bench;
  private StealthBrewKit kit;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillBrewing.class));
    kit = new StealthBrewKit(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnseenHitSpendsAHotbarPotionAndDosesOneLevelUpAtTwiceTheLength() {
    learn(1);
    assertThat(bench.handler("stealth", "brewing", AbilitySlot.FIRST, CoatedAmbush.class)).isNotNull();
    bench.player.inventory().setItem(3, weakness("potion"));
    PairTests.unseen(bench);
    StealthPairMob mob = PairTests.mob(bench);

    bench.kit.hit(bench.player, mob, 1D, false);

    assertThat(mob.effect(WEAKNESS).durationTicks()).isEqualTo(400);
    assertThat(mob.effect(WEAKNESS).amplifier()).isEqualTo(1);
    assertThat(bench.player.inventory().item(3).type()).isEqualTo(GLASS_BOTTLE);
  }

  @Test
  void theOffHandPotionIsUsedAndAThrownBottleIsUsedUp() {
    learn(1);
    bench.player.setEquipment(EquipmentSlot.OFF_HAND, weakness("splash_potion"));
    PairTests.unseen(bench);
    StealthPairMob mob = PairTests.mob(bench);

    bench.kit.hit(bench.player, mob, 1D, false);

    assertThat(mob.hasEffect(WEAKNESS)).isTrue();
    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void aStackLosesOneBottleAndAPotionWithNothingHarmfulIsLeftAlone() {
    learn(1);
    ItemRef stack = weakness("potion");
    stack.setAmount(3);
    bench.player.inventory().setItem(1, kit.potion("potion", EffectInstance.of(Id.minecraft("speed"), 600, 0)));
    bench.player.inventory().setItem(2, stack);
    PairTests.unseen(bench);
    StealthPairMob mob = PairTests.mob(bench);

    bench.kit.hit(bench.player, mob, 1D, false);

    assertThat(bench.player.inventory().item(2).amount()).isEqualTo(2);
    assertThat(bench.player.inventory().item(1).type()).isEqualTo(Id.minecraft("potion"));
    assertThat(mob.effect(Id.minecraft("speed"))).isNull();
  }

  @Test
  void theRadiusGrowsWithTheLevel() {
    learn(1);
    StealthPairMob target = PairTests.mob(bench);
    StealthPairMob near = StealthPairMob.at(bench.world, 5D, SignatureBench.Y, 0.5D);
    StealthPairMob far = StealthPairMob.at(bench.world, 6D, SignatureBench.Y, 0.5D);
    bench.player.inventory().setItem(0, weakness("potion"));
    PairTests.unseen(bench);

    bench.kit.hit(bench.player, target, 1D, false);

    assertThat(near.hasEffect(WEAKNESS)).as("2.5 blocks at level 1").isTrue();
    assertThat(far.hasEffect(WEAKNESS)).as("3.5 blocks at level 1").isFalse();
    bench.close();
    start();
    learn(3);
    target = PairTests.mob(bench);
    StealthPairMob edge = StealthPairMob.at(bench.world, 7D, SignatureBench.Y, 0.5D);
    bench.player.inventory().setItem(0, weakness("potion"));
    PairTests.unseen(bench);

    bench.kit.hit(bench.player, target, 1D, false);

    assertThat(edge.hasEffect(WEAKNESS)).as("4.5 blocks at level 3").isTrue();
  }

  @Test
  void theDosedNeighboursAreQuietTowardYou() {
    learn(1);
    StealthPairMob target = PairTests.mob(bench);
    StealthPairMob neighbour = StealthPairMob.at(bench.world, 4D, SignatureBench.Y, 0.5D);
    bench.player.inventory().setItem(0, weakness("potion"));
    PairTests.unseen(bench);

    bench.kit.hit(bench.player, target, 1D, false);

    assertThat(neighbour.effect(WEAKNESS).amplifier()).isEqualTo(1);
    assertThat(StealthCore.isQuietHit(bench.player.uuid(), neighbour.uuid())).isTrue();
  }

  @Test
  void aPlayerGetsTheNormalValues() {
    learn(1);
    FakePlayer other = bench.platform.player("Other", 2.5D, SignatureBench.Y, 0.5D);
    bench.player.inventory().setItem(0, weakness("potion"));
    PairTests.unseen(bench);

    bench.adapt.post(new EntityDamageByEntityEvent(other, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));

    LivingRef hit = other;
    assertThat(hit.effect(WEAKNESS)).isNotNull();
    assertThat(hit.effect(WEAKNESS).durationTicks()).isEqualTo(200);
    assertThat(hit.effect(WEAKNESS).amplifier()).isZero();
  }

  @Test
  void aSeenHitKeepsThePotion() {
    learn(3);
    bench.player.inventory().setItem(0, weakness("potion"));
    StealthPairMob mob = PairTests.mob(bench);

    bench.kit.hit(bench.player, mob, 1D, false);

    assertThat(mob.hasEffect(WEAKNESS)).isFalse();
    assertThat(bench.player.inventory().item(0).type()).isEqualTo(Id.minecraft("potion"));
  }

  @Test
  void aCancelledHitSpendsNothing() {
    learn(1);
    bench.player.inventory().setItem(0, weakness("potion"));
    PairTests.unseen(bench);
    StealthPairMob mob = PairTests.mob(bench);
    EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(mob, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY);
    hit.setCancelled(true);

    bench.adapt.post(hit);

    assertThat(mob.hasEffect(WEAKNESS)).isFalse();
    assertThat(bench.player.inventory().item(0).type()).isEqualTo(Id.minecraft("potion"));
  }

  @Test
  void theCooldownKeepsTheNextBottleAndShortensWithTheLevel() {
    learn(1);
    CoatedAmbush ambush = bench.handler("stealth", "brewing", AbilitySlot.FIRST, CoatedAmbush.class);
    bench.player.inventory().setItem(0, weakness("potion"));
    bench.player.inventory().setItem(1, weakness("potion"));
    PairTests.unseen(bench);
    StealthPairMob first = PairTests.mob(bench);
    StealthPairMob second = StealthPairMob.at(bench.world, 2.5D, SignatureBench.Y, 6D);

    bench.kit.hit(bench.player, first, 1D, false);
    bench.kit.hit(bench.player, second, 1D, false);

    assertThat(bench.ready(ambush)).isFalse();
    assertThat(second.hasEffect(WEAKNESS)).isFalse();
    assertThat(bench.player.inventory().item(1).type()).isEqualTo(Id.minecraft("potion"));
    assertThat(ambush.cooldownMillis(1)).isEqualTo(6_000L);
    assertThat(ambush.cooldownMillis(3)).isEqualTo(4_000L);
  }

  @Test
  void itFiresWhenDeathMarkKillsTheTarget() {
    learn(1);
    bench.upgrade("stealth", DeathMark.class, 1);
    StealthPairMob target = PairTests.mob(bench);
    StealthPairMob neighbour = StealthPairMob.at(bench.world, 4D, SignatureBench.Y, 0.5D);
    target.setHealth(1D);
    bench.player.inventory().setItem(0, weakness("potion"));
    PairTests.unseen(bench);

    bench.kit.hit(bench.player, target, 5D, false);

    assertThat(neighbour.hasEffect(WEAKNESS)).isTrue();
    assertThat(bench.player.inventory().item(0).type()).isEqualTo(GLASS_BOTTLE);
  }

  private void learn(int level) {
    bench.ability("stealth", "brewing", AbilitySlot.FIRST, level);
  }

  private ItemRef weakness(String type) {
    return kit.potion(type, EffectInstance.of(WEAKNESS, 200, 0));
  }
}
