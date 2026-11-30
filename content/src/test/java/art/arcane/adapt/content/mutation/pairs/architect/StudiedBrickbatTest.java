package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import java.util.ArrayList;
import java.util.List;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Discovery, third ability: Studied Brickbat rolls extra loot on new species. */
class StudiedBrickbatTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "discovery", SkillDiscovery.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aBrickbatKillOfANewSpeciesDropsAnExtraRoll() {
    rig.learn(AbilitySlot.THIRD, 2, StudiedBrickbat.class);
    rig.bench.upgrade("discovery", ExplorersLuck.class, 3);
    rig.brickbat(5, "stone", 5);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);
    rig.bench.platform.host().animals().setLoot(zombie, List.of(FakeItem.of("rotten_flesh")));
    rig.throwAt(zombie);
    List<ItemRef> drops = new ArrayList<>();

    EntityDeathEvent death = rig.bench.adapt.post(new EntityDeathEvent(zombie, rig.bench.player, rig.bench.player, rig.bench.player,
        DamageCause.ENTITY_ATTACK, drops, 0));

    assertThat(death.drops()).extracting(ItemRef::type).contains(Id.minecraft("rotten_flesh"));
  }

  @Test
  void anOrdinaryKillDropsNothingExtra() {
    rig.learn(AbilitySlot.THIRD, 3, StudiedBrickbat.class);
    rig.bench.upgrade("discovery", ExplorersLuck.class, 3);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);
    rig.bench.platform.host().animals().setLoot(zombie, List.of(FakeItem.of("rotten_flesh")));
    List<ItemRef> drops = new ArrayList<>();

    rig.bench.adapt.post(new EntityDeathEvent(zombie, rig.bench.player, rig.bench.player, rig.bench.player,
        DamageCause.ENTITY_ATTACK, drops, 0));

    assertThat(drops).isEmpty();
  }
}
