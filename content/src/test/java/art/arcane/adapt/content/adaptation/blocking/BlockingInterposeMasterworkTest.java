package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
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

/** A masterworked Interpose costs the max-level exhaustion and reaches twice as far. */
class BlockingInterposeMasterworkTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillBlocking.class));
    Adaptation<?> interpose = bench.registry.getSkill("blocking").getAdaptations().stream()
        .filter(BlockingInterpose.class::isInstance).findFirst().orElseThrow();
    bench.profile.getData().getSkillLine("blocking").setAdaptation(interpose, interpose.getMaxLevel());
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.setSneaking(true);
    bench.player.setBlocking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMasterworkedInterposeCostsTheSameExhaustionAsTheMaxLevel() {
    FakePlayer ally = ally("Near", 2.5D);
    float plain = interpose(ally);
    masterwork();

    float masterworked = interpose(ally);

    assertThat(plain).isPositive();
    assertThat(masterworked).isEqualTo(plain);
  }

  @Test
  void aMasterworkedInterposeCoversAnAllyPastTheMaxLevelReach() {
    FakePlayer ally = ally("Far", 12.5D);
    assertThat(hit(ally).damage()).isCloseTo(10D, within(0.001D));
    masterwork();

    assertThat(hit(ally).damage()).isLessThan(10D);
  }

  private float interpose(FakePlayer ally) {
    bench.player.setExhaustion(0F);
    assertThat(hit(ally).damage()).isLessThan(10D);
    bench.advance(1);
    return bench.player.exhaustion();
  }

  private EntityDamageByEntityEvent hit(FakePlayer ally) {
    FakeLiving zombie = MutationKit.zombie(bench.world, ally.location().x() + 1D, SignatureBench.Y, 1.5D);
    return BridgedPost.post(bench.adapt.bus(), () -> new EntityDamageByEntityEvent(ally, zombie, zombie,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));
  }

  private FakePlayer ally(String name, double x) {
    FakePlayer ally = bench.platform.player(name, x, SignatureBench.Y, 0.5D);
    ally.setHealth(ally.maxHealth() * 0.2D);
    return ally;
  }

  private void masterwork() {
    PlayerProfile owner = AdaptApi.players().require(bench.player);
    owner.skill(SkillBlocking.ID).setLevel(100);
    assertThat(owner.masterwork(SkillBlocking.ID).succeeded()).isTrue();
  }
}
