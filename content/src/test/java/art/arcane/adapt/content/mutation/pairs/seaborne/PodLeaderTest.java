package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Taming, first ability: Pod Leader turns a fed dolphin into a pet for a while. */
class PodLeaderTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillTaming.class, "taming");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aFedDolphinGoesForWhateverHitsYou() {
    sea.ability(AbilitySlot.FIRST, 1, PodLeader.class);
    SeaMob dolphin = dolphin();
    sea.bench.player.inventory().setMainHand(new FakeItem(Id.minecraft("cod"), 2));

    sea.bench.adapt.post(new PlayerInteractEntityEvent(sea.bench.player, dolphin, Hand.MAIN_HAND, Vec3.ZERO));
    FakeLiving zombie = sea.zombie(2D);
    sea.bench.adapt.post(new EntityDamageByEntityEvent(sea.bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, FinalDamage.IDENTITY));
    sea.bench.advance(1);

    assertThat(dolphin.target()).isSameAs(zombie);
    assertThat(sea.bench.player.inventory().mainHand().amount()).isEqualTo(1);
  }

  @Test
  void feedingWithoutFishDoesNothing() {
    sea.ability(AbilitySlot.FIRST, 3, PodLeader.class);
    SeaMob dolphin = dolphin();

    sea.bench.adapt.post(new PlayerInteractEntityEvent(sea.bench.player, dolphin, Hand.MAIN_HAND, Vec3.ZERO));
    FakeLiving zombie = sea.zombie(2D);
    sea.bench.adapt.post(new EntityDamageByEntityEvent(sea.bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, FinalDamage.IDENTITY));
    sea.bench.advance(1);

    assertThat(dolphin.target()).isNull();
  }

  @Test
  void bondingTakesTheFeedFromVanillaFeeding() {
    sea.ability(AbilitySlot.FIRST, 1, PodLeader.class);
    SeaMob dolphin = dolphin();
    sea.bench.player.inventory().setMainHand(new FakeItem(Id.minecraft("cod"), 2));

    PlayerInteractEntityEvent feed = sea.bench.adapt.post(new PlayerInteractEntityEvent(sea.bench.player, dolphin,
        Hand.MAIN_HAND, Vec3.ZERO));

    assertThat(feed.isCancelled()).isTrue();
  }

  private SeaMob dolphin() {
    return sea.bench.world.add(new SeaMob(Id.minecraft("dolphin"), new Loc(sea.bench.world, 2.5D, SignatureBench.Y, 0.5D)));
  }
}
