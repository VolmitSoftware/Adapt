package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Crafting, first ability: Heirloom ages crafted gear with real use and rewinds it from breaking. */
class HeirloomTest {
  private static final Id MOB_ATTACK = Id.minecraft("mob_attack");
  private static final Id PLAYER_ATTACK = Id.minecraft("player_attack");
  private static final int SWORD_DURABILITY = 1561;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Heirloom heirloom;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillCrafting.class));
    bench.world.set(3, SignatureBench.Y, 3, "stone");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("chronos", "crafting", AbilitySlot.FIRST, level);
    heirloom = bench.handler("chronos", "crafting", AbilitySlot.FIRST, Heirloom.class);
  }

  private ItemRef sword(boolean mine) {
    ItemRef sword = FakeItem.tool("netherite_sword", SWORD_DURABILITY);
    if (mine) {
      Forging.stamp(sword, bench.player);
    }
    bench.player.inventory().setMainHand(sword);
    return sword;
  }

  private void dig(int times) {
    BlockRef stone = bench.world.blockAt(3, SignatureBench.Y, 3);
    for (int i = 0; i < times; i++) {
      bench.adapt.post(new BlockBreakEvent(bench.player, stone, true, 0));
      bench.advance(20);
    }
  }

  private int use() {
    Integer use = bench.player.inventory().mainHand().data().get(Heirloom.USE);
    return use == null ? 0 : use;
  }

  private EntityDamageByEntityEvent hit(FakeLiving victim, FakeLiving attacker, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, attacker, attacker, DamageCause.ENTITY_ATTACK,
        attacker instanceof FakePlayer ? PLAYER_ATTACK : MOB_ATTACK, damage, false, FinalDamage.IDENTITY, (double base) -> 0D));
  }

  @Test
  void craftedGearTakesTheMakersMarkInTheResultSlot() {
    learn(1);
    PrepareItemCraftEvent prepare = bench.adapt.post(new PrepareItemCraftEvent(bench.player, List.of(),
        Id.minecraft("diamond_sword"), CraftItemEvent.RecipeKind.SHAPED, false, FakeItem.tool("diamond_sword", 1561)));

    assertThat(Forging.craftedBy(prepare.result(), bench.player)).isTrue();
  }

  @Test
  void onlyItemsYouCraftedAge() {
    learn(1);
    sword(false);
    dig(3);
    assertThat(use()).isZero();

    ItemRef theirs = sword(false);
    Forging.stamp(theirs, bench.platform.player("Smith", 5.5D, SignatureBench.Y, 5.5D));
    bench.player.inventory().setMainHand(theirs);
    dig(3);
    assertThat(use()).isZero();

    sword(true);
    dig(3);
    assertThat(use()).isEqualTo(3);
  }

  @Test
  void useCountsAtMostOncePerSecond() {
    learn(1);
    sword(true);
    BlockRef stone = bench.world.blockAt(3, SignatureBench.Y, 3);
    for (int i = 0; i < 5; i++) {
      bench.adapt.post(new BlockBreakEvent(bench.player, stone, true, 0));
    }

    assertThat(use()).isEqualTo(1);
  }

  @Test
  void anHourOfRealUseAddsAStage() {
    learn(1);
    sword(true);
    List<AdaptEffectEvent> cues = new ArrayList<>();
    bench.adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && Heirloom.CUE.equals(event.cue())) {
        cues.add(event);
      }
    });

    dig(3599);
    assertThat(Heirloom.stage(bench.player.inventory().mainHand())).isZero();
    dig(1);

    ItemRef aged = bench.player.inventory().mainHand();
    assertThat(Heirloom.stage(aged)).isEqualTo(1);
    assertThat(((FakeItem) aged).attributeModifier(Attributes.ATTACK_DAMAGE, Id.adapt("heirloom")).amount())
        .isCloseTo(0.5D, within(1.0E-9D));
    assertThat(cues).singleElement().satisfies((AdaptEffectEvent event) -> assertThat(event.args().number("stage", -1D)).isEqualTo(1D));
    assertThat(bench.profile.getData().getStat("chronos.heirloom.stages")).isEqualTo(1D);
  }

  @Test
  void stagesStopAtTheLevelCap() {
    learn(1);
    heirloom.getConfig().secondsPerStage = 1;
    sword(true);

    dig(8);

    assertThat(Heirloom.stage(bench.player.inventory().mainHand())).isEqualTo(3);
  }

  @Test
  void aHigherLevelLetsGearGrowFurther() {
    learn(3);
    heirloom.getConfig().secondsPerStage = 1;
    sword(true);

    dig(8);

    ItemRef aged = bench.player.inventory().mainHand();
    assertThat(Heirloom.stage(aged)).isEqualTo(5);
    assertThat(((FakeItem) aged).attributeModifier(Attributes.ATTACK_DAMAGE, Id.adapt("heirloom")).amount())
        .isCloseTo(2.5D, within(1.0E-9D));
  }

  @Test
  void placedBlocksAndFarmedMobsAddNoUse() {
    learn(1);
    sword(true);
    PlacedBlocks placed = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(bench.world.blockAt(3, SignatureBench.Y, 3), bench.player);
      dig(1);
    } finally {
      placed.uninstall();
    }
    assertThat(use()).as("placed").isZero();
    FakeLiving farmed = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);
    hit(farmed, bench.player, 6D);

    assertThat(use()).isZero();

    hit(MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 3.5D), bench.player, 6D);
    assertThat(use()).isEqualTo(1);
  }

  @Test
  void attackBonusCountsHalfOnPlayers() {
    learn(3);
    heirloom.getConfig().secondsPerStage = 1;
    sword(true);
    dig(5);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    double onPlayer = hit(rival, bench.player, 10D).damage();
    double onMob = hit(MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 3.5D), bench.player, 10D).damage();

    assertThat(onPlayer).isCloseTo(10D - 2.5D * 0.5D, within(1.0E-9D));
    assertThat(onMob).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aBreakingItemIsRewoundForStoredTime() {
    learn(1);
    ItemRef sword = sword(true);
    sword.setDamage(SWORD_DURABILITY - 1);
    bench.player.inventory().setMainHand(sword);
    bench.player.inventory().setItem(8, ChronoTimeBottle.withStoredSeconds(100D));

    PlayerItemDamageEvent save = bench.adapt.post(new PlayerItemDamageEvent(bench.player, bench.player.inventory().mainHand(), 1, 1));

    int left = (int) Math.ceil(SWORD_DURABILITY * 0.1D);
    assertThat(save.damage()).isZero();
    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(SWORD_DURABILITY - left);
    assertThat(ChronoTimeBottle.getStoredSeconds(bench.player.inventory().item(8))).isCloseTo(70D, within(1.0E-6D));

    ItemRef again = bench.player.inventory().mainHand();
    again.setDamage(SWORD_DURABILITY - 1);
    bench.player.inventory().setMainHand(again);
    PlayerItemDamageEvent second = bench.adapt.post(new PlayerItemDamageEvent(bench.player, bench.player.inventory().mainHand(), 1, 1));
    assertThat(second.damage()).isEqualTo(1);
  }

  @Test
  void withoutStoredTimeTheItemBreaksAsNormal() {
    learn(3);
    ItemRef sword = sword(true);
    sword.setDamage(SWORD_DURABILITY - 1);
    bench.player.inventory().setMainHand(sword);

    PlayerItemDamageEvent hit = bench.adapt.post(new PlayerItemDamageEvent(bench.player, bench.player.inventory().mainHand(), 1, 1));

    assertThat(hit.damage()).isEqualTo(1);
    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(SWORD_DURABILITY - 1);
  }

  @Test
  void tradedItemsKeepTheirAgeAndNothingIsCopied() {
    learn(3);
    heirloom.getConfig().secondsPerStage = 1;
    sword(true);
    dig(4);
    ItemRef aged = bench.player.inventory().mainHand();
    bench.player.inventory().setMainHand(FakeItem.empty());
    FakePlayer buyer = bench.platform.player("Buyer", 4.5D, SignatureBench.Y, 4.5D);
    buyer.inventory().setMainHand(aged);
    Integer before = aged.data().get(Heirloom.USE);

    bench.adapt.post(new BlockBreakEvent(buyer, bench.world.blockAt(3, SignatureBench.Y, 3), true, 0));

    ItemRef held = buyer.inventory().mainHand();
    assertThat(Heirloom.stage(held)).isEqualTo(4);
    assertThat(held.data().get(Heirloom.USE)).isEqualTo(before);
    assertThat(bench.count(Id.minecraft("netherite_sword"))).isZero();
  }
}
