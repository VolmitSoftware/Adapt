package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.content.adaptation.nether.upgraded.Brimstone;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.testkit.FakeProjectile;
import java.util.ArrayList;
import java.util.List;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Nether, third ability: Ghast Bulwark blast proofs blocks after a softened fireball. */
class GhastBulwarkTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "nether", SkillNether.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aBlockPlacedRightAfterAWardedFireballIsBlastProof() {
    rig.learn(AbilitySlot.THIRD, 1, GhastBulwark.class);
    rig.bench.upgrade("nether", Brimstone.class, 3);
    FakeProjectile fireball = rig.bench.world.add(new FakeProjectile(Id.minecraft("fireball"), new Loc(rig.bench.world, 0.5D, SignatureBench.Y + 1, 3.5D)));
    fireball.trait(EntityTrait.FIREBALL);
    fireball.setShooter(rig.bench.world.add(new FakeLiving(Id.minecraft("ghast"), new Loc(rig.bench.world, 0.5D, SignatureBench.Y + 8, 20.5D))));
    rig.bench.adapt.post(new EntityDamageByEntityEvent(rig.bench.player, fireball, fireball, DamageCause.PROJECTILE,
        Id.minecraft("fireball"), 6D, false, FinalDamage.IDENTITY));
    BlockRef wall = rig.place(0, SignatureBench.Y, 2, "cobblestone");
    List<BlockRef> blasted = new ArrayList<>(List.of(wall));

    EntityExplodeEvent blast = rig.bench.adapt.post(new EntityExplodeEvent(fireball, wall.location(), blasted, 1F));

    assertThat(blast.blocks()).isEmpty();
  }

  @Test
  void withoutAFireballBlocksStayOrdinary() {
    rig.learn(AbilitySlot.THIRD, 3, GhastBulwark.class);
    rig.bench.upgrade("nether", Brimstone.class, 3);
    BlockRef wall = rig.place(0, SignatureBench.Y, 2, "cobblestone");
    List<BlockRef> blasted = new ArrayList<>(List.of(wall));

    EntityExplodeEvent blast = rig.bench.adapt.post(new EntityExplodeEvent(rig.zombie(0.5D, SignatureBench.Y, 4.5D), wall.location(), blasted, 1F));

    assertThat(blast.blocks()).containsExactly(wall);
  }
}
