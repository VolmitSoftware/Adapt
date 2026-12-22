package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophies;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

/** Nether leading Hunter, first ability: Hunting Skull sends a wither skull along your blood trail. */
class HuntingSkullTest {
  private static final Id SKULL = Id.minecraft("wither_skull");

  @TempDir
  Path data;

  private NetherBench nether;
  private FakePlayer player;
  private StalkersTrail trail;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillHunter.class, "hunter");
    player = nether.bench.player;
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  private HuntingSkull learn(int level) {
    HuntingSkull ability = nether.learn(AbilitySlot.FIRST, level, HuntingSkull.class);
    trail = nether.bench.upgrade("hunter", StalkersTrail.class, 1);
    return ability;
  }

  @Test
  void aSwapWithNoTrailIsAnOrdinarySwapAndSendsNothing() {
    learn(1);
    nether.zombie(6.5D, 0.5D);

    assertThat(swap().isCancelled()).isFalse();
    assertThat(skulls()).isEmpty();
  }

  @Test
  void aTrailedCreatureDrawsASkullThatHeadsForIt() {
    learn(1);
    FakeLiving prey = trailed(6.5D, 0.5D);

    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isTrue();
    assertThat(skulls()).hasSize(1);
    assertThat(skulls().get(0).velocity().x()).isGreaterThan(0D);
    assertThat(prey.isDead()).isFalse();
  }

  @Test
  void theSkullFollowsTheTrailPointsBeforeTheCreature() {
    learn(1);
    FakeLiving prey = trailed(0.5D, 6.5D);
    trail.onTick();
    prey.teleport(new Loc(nether.bench.world, 8.5D, SignatureBench.Y, 6.5D), TeleportCause.PLUGIN);
    trail.onTick();

    swap();

    EntityRef skull = skulls().get(0);
    assertThat(Math.abs(skull.velocity().x())).isLessThan(Math.abs(skull.velocity().z()) * 0.2D);
  }

  @Test
  void aKillByTheSkullCountsAsAPreciseKill() {
    learn(1);
    FakeLiving prey = trailed(6.5D, 0.5D);
    swap();
    nether.bench.advance(6);

    prey.setHealth(0D);
    EntityDeathEvent death = nether.bench.adapt.post(new EntityDeathEvent(prey, player, player, player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));

    assertThat(HunterTrophies.precision(death, player, 1000D).precise()).isTrue();
  }

  @Test
  void aKillWithoutTheSkullIsNotPrecise() {
    learn(1);
    FakeLiving prey = trailed(6.5D, 0.5D);

    prey.setHealth(0D);
    EntityDeathEvent death = nether.bench.adapt.post(new EntityDeathEvent(prey, player, player, player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));

    assertThat(HunterTrophies.precision(death, player, 1000D).precise()).isFalse();
  }

  @Test
  void theRangeGrowsWithTheLevel() {
    HuntingSkull ability = learn(1);
    trailed(40.5D, 0.5D);

    assertThat(ability.getConfig().rangeByLevel).containsExactly(32D, 48D, 64D);
    assertThat(swap().isCancelled()).isFalse();
    assertThat(skulls()).isEmpty();

    nether.learn(AbilitySlot.FIRST, 2, HuntingSkull.class);
    assertThat(swap().isCancelled()).isTrue();
    assertThat(skulls()).hasSize(1);
  }

  @Test
  void theCooldownFallsWithTheLevelAndBlocksARepeat() {
    HuntingSkull ability = learn(1);
    trailed(6.5D, 0.5D);
    swap();

    assertThat(ability.cooldownMillis(1)).isEqualTo(12_000L);
    assertThat(ability.cooldownMillis(2)).isEqualTo(10_000L);
    assertThat(ability.cooldownMillis(3)).isEqualTo(8_000L);
    assertThat(swap().isCancelled()).isFalse();
    assertThat(skulls()).hasSize(1);
  }

  @Test
  void aPlayerOnTheTrailIsNeverHunted() {
    learn(1);
    FakePlayer rival = nether.bench.platform.player("Rival", 6.5D, SignatureBench.Y, 0.5D);
    trail.wounds.mark(player, rival, 2_000L, 64D, 64);

    assertThat(swap().isCancelled()).isFalse();
    assertThat(skulls()).isEmpty();
  }

  private FakeLiving trailed(double x, double z) {
    FakeLiving prey = nether.zombie(x, z);
    nether.bench.platform.host().track(prey);
    trail.wounds.mark(player, prey, 2_000L, 64D, 64);
    assertThat(trail.trailedPrey(player)).isSameAs(prey);
    return prey;
  }

  private PlayerSwapHandItemsEvent swap() {
    return nether.bench.adapt.post(new PlayerSwapHandItemsEvent(player, FakeItem.of("stone"), player.inventory().mainHand()));
  }

  private List<EntityRef> skulls() {
    List<EntityRef> found = new ArrayList<>();
    for (EntityRef entity : nether.bench.world.entities()) {
      if (SKULL.equals(entity.type())) {
        found.add(entity);
      }
    }
    return found;
  }
}
