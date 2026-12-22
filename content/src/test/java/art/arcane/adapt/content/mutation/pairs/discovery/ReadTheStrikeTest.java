package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Blocking, first ability: Read the Strike parries a read creature's next attack. */
class ReadTheStrikeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillBlocking.class));
    zombie = DiscoveryMob.zombie(bench, 0.5D, 3.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aReadCreaturesAttackIsParriedWithAShieldInHand() {
    read(1);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));

    assertThat(struck().isCancelled()).isTrue();
    assertThat(bench.player.totalExperience()).isEqualTo(3);
  }

  @Test
  void theTopLevelKeepsTheParryReadyLonger() {
    bench.ability("discovery", "blocking", AbilitySlot.FIRST, 3);
    ReadTheStrike strike = bench.handler("discovery", "blocking", AbilitySlot.FIRST, ReadTheStrike.class);

    assertThat(strike.windowMillis(3)).isGreaterThan(strike.windowMillis(1));
  }

  @Test
  void withoutAShieldTheAttackLands() {
    read(3);

    assertThat(struck().isCancelled()).isFalse();
  }

  @Test
  void theSameCreatureIsNotParriedAgainInsideItsCooldown() {
    read(1);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    assertThat(struck().isCancelled()).isTrue();

    bench.handler("discovery", "blocking", AbilitySlot.FIRST, ReadTheStrike.class).onTick();
    bench.advance(2);

    assertThat(struck().isCancelled()).isFalse();
  }

  @Test
  void aParryPlaysItsCue() {
    read(1);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "parry");

    struck();

    assertThat(cues).hasSize(1);
  }

  private void read(int level) {
    bench.ability("discovery", "blocking", AbilitySlot.FIRST, level);
    bench.handler("discovery", "blocking", AbilitySlot.FIRST, ReadTheStrike.class).onTick();
    bench.advance(2);
  }

  private EntityDamageByEntityEvent struck() {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
