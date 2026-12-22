package art.arcane.adapt.content.adaptation.rift.upgraded;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftAnchors;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.mutation.signature.Waystones;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The trip rules Waystones gives Pocket Realm: a 2 second channel, one pearl, and dimensions only from level 3. */
class WaystoneTripTest {
  private static final Id PEARL = Id.minecraft("ender_pearl");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private PocketRealm realm;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillDiscovery.class));
    for (int x = -4; x <= 40; x++) {
      for (int z = -4; z <= 4; z++) {
        bench.world.set(x, Y - 1, z, "stone");
      }
    }
    bench.player.inventory().setItem(10, new FakeItem(PEARL, 3));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aTripChannelsTwoSecondsThenArrivesForOnePearl() {
    RiftAnchors.Anchor waystone = ready(1);

    realm.travel(bench.player, waystone);
    bench.advance(30);
    assertThat(bench.player.location().blockX()).as("still channelling at 1.5 s").isZero();
    bench.advance(14);

    assertThat(bench.player.location().blockX()).isEqualTo(30);
    assertThat(pearls()).isEqualTo(2);
  }

  @Test
  void damageBreaksTheChannelAndCostsNothing() {
    RiftAnchors.Anchor waystone = ready(1);

    realm.travel(bench.player, waystone);
    bench.advance(10);
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_EXPLOSION, Id.minecraft("explosion"), 2D,
        FinalDamage.IDENTITY));
    bench.advance(40);

    assertThat(bench.player.location().blockX()).isZero();
    assertThat(pearls()).isEqualTo(3);
  }

  @Test
  void anotherDimensionIsReachedOnlyFromLevelThree() {
    ready(2);
    FakeWorld other = new FakeWorld("far_end");
    RiftAnchors.Anchor far = realm.addWaystone(bench.player, new Loc(other, 5D, 61D, 5D), "structure:far", "End City");
    assertThat(far).isNotNull();

    assertThat(realm.reaches(bench.player, far, 3)).as("level 2").isFalse();
    bench.kit.learn("rift", "discovery", AbilitySlot.FIRST, 3);
    assertThat(realm.reaches(bench.player, far, 3)).as("level 3").isTrue();
  }

  @Test
  void aWaystoneInYourOwnWorldIsReachedAtEveryLevel() {
    RiftAnchors.Anchor waystone = ready(1);

    assertThat(realm.reaches(bench.player, waystone, 1)).isTrue();
  }

  private RiftAnchors.Anchor ready(int level) {
    bench.ability("rift", "discovery", AbilitySlot.FIRST, level);
    realm = bench.upgrade("rift", PocketRealm.class, 3);
    RiftAnchors.Anchor waystone = realm.addWaystone(bench.player, new Loc(bench.world, 30D, 61D, 0D), "structure:a", "Village");
    assertThat(waystone).isNotNull();
    assertThat(bench.handler("rift", "discovery", AbilitySlot.FIRST, Waystones.class)).isNotNull();
    return waystone;
  }

  private int pearls() {
    int count = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(PEARL)) {
        count += item.amount();
      }
    }
    return count;
  }
}
