package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Nether leading Enchanting, second ability: Kindled Blade burns levels for a burst of damage and sear. */
class KindledBladeTest {
  @TempDir
  Path data;

  private NetherBench nether;
  private FakePlayer player;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillEnchanting.class, "enchanting");
    NetherBench.disable(Id.adapt("nether/magma_skin"));
    player = nether.bench.player;
    player.setLevel(10);
    zombie = nether.zombie(1.5D, 1.5D);
    sword(5, 2);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aSneakSwapWithAnEnchantedWeaponSpendsThreeLevelsAndStartsTheBurst() {
    nether.learn(AbilitySlot.SECOND, 1, KindledBlade.class);
    player.setSneaking(true);

    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isTrue();
    assertThat(player.level()).isEqualTo(7);
    assertThat(hit().damage()).isEqualTo(4D + 7D);
    assertThat(NetherBurn.state(zombie)).isNotNull();
  }

  @Test
  void aPlainSwapStillSwaps() {
    nether.learn(AbilitySlot.SECOND, 1, KindledBlade.class);

    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isFalse();
    assertThat(player.level()).isEqualTo(10);
    assertThat(hit().damage()).isEqualTo(4D);
  }

  @Test
  void theBonusIsTheEnchantmentLevelsUpToTheCap() {
    nether.learn(AbilitySlot.SECOND, 1, KindledBlade.class);
    player.setSneaking(true);
    sword(5, 5, 5, 5, 5);
    swap();

    assertThat(hit().damage()).isEqualTo(4D + 8D);
  }

  @Test
  void aHigherLevelRaisesTheCap() {
    nether.learn(AbilitySlot.SECOND, 3, KindledBlade.class);
    player.setSneaking(true);
    sword(5, 5, 5, 5, 5);
    swap();

    assertThat(hit().damage()).isEqualTo(4D + 16D);
  }

  @Test
  void theBurstLastsSixSevenAndEightSeconds() {
    KindledBlade ability = nether.learn(AbilitySlot.SECOND, 1, KindledBlade.class);

    assertThat(ability.getConfig().durationMillisByLevel).containsExactly(6000L, 7000L, 8000L);
  }

  @Test
  void theBurstEnds() {
    KindledBlade ability = nether.learn(AbilitySlot.SECOND, 1, KindledBlade.class);
    ability.getConfig().durationMillisByLevel = new long[]{-1L, -1L, -1L};
    player.setSneaking(true);
    swap();

    assertThat(hit().damage()).isEqualTo(4D);
  }

  @Test
  void theCooldownFallsWithTheLevelAndBlocksARepeat() {
    KindledBlade ability = nether.learn(AbilitySlot.SECOND, 1, KindledBlade.class);
    player.setSneaking(true);
    swap();

    assertThat(ability.cooldownMillis(1)).isEqualTo(30_000L);
    assertThat(ability.cooldownMillis(2)).isEqualTo(25_000L);
    assertThat(ability.cooldownMillis(3)).isEqualTo(20_000L);
    assertThat(swap().isCancelled()).isFalse();
    assertThat(player.level()).isEqualTo(7);
  }

  @Test
  void withFewerThanThreeLevelsItFails() {
    nether.learn(AbilitySlot.SECOND, 1, KindledBlade.class);
    player.setSneaking(true);
    player.setLevel(2);

    assertThat(swap().isCancelled()).isFalse();
    assertThat(player.level()).isEqualTo(2);
    assertThat(hit().damage()).isEqualTo(4D);
  }

  @Test
  void anUnenchantedWeaponDoesNothing() {
    nether.learn(AbilitySlot.SECOND, 1, KindledBlade.class);
    player.setSneaking(true);
    player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(swap().isCancelled()).isFalse();
    assertThat(player.level()).isEqualTo(10);
  }

  @Test
  void theBonusIsHalvedAgainstPlayers() {
    nether.learn(AbilitySlot.SECOND, 1, KindledBlade.class);
    player.setSneaking(true);
    swap();
    FakePlayer other = nether.bench.platform.player("Other", 2.5D, 61, 0.5D);

    EntityDamageByEntityEvent hit = nether.bench.kit.hit(player, other, 4D, false);

    assertThat(hit.damage()).isEqualTo(4D + 3.5D);
  }

  @Test
  void anArrowLoosedDuringTheBurstCarriesTheBonus() {
    nether.learn(AbilitySlot.SECOND, 1, KindledBlade.class);
    player.setSneaking(true);
    player.holding(FakeItem.tool("bow", 385).enchant("power", 5).enchant("flame", 1));
    swap();
    FakeProjectile arrow = nether.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), player.location()));
    arrow.setShooter(player);
    nether.launch(arrow);

    EntityDamageByEntityEvent hit = nether.bench.adapt.post(new EntityDamageByEntityEvent(zombie, arrow, player,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 6D, false, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isEqualTo(6D + 6D);
  }

  private void sword(int... levels) {
    FakeItem sword = FakeItem.tool("iron_sword", 250);
    String[] names = {"sharpness", "fire_aspect", "unbreaking", "looting", "knockback"};
    for (int index = 0; index < levels.length; index++) {
      sword.enchant(names[index], levels[index]);
    }
    player.holding(sword);
  }

  private PlayerSwapHandItemsEvent swap() {
    return nether.bench.adapt.post(new PlayerSwapHandItemsEvent(player, FakeItem.of("stone"), player.inventory().mainHand()));
  }

  private EntityDamageByEntityEvent hit() {
    return nether.bench.kit.hit(player, zombie, 4D, false);
  }
}
