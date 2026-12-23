package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectWirelessRedstone;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Set;

/**
 * Architect leading Ranged, third ability: an arrow hitting a lever or stone button you placed sends a Wireless Redstone
 * pulse from it, as a Redstone Remote bound to it would. Wooden buttons are left out because vanilla arrows press them.
 */
public final class SignalArrow extends PairAbility<SignalArrow.Config> {
  private static final Set<Id> COMPONENTS = Set.of(Id.minecraft("lever"), Id.minecraft("stone_button"),
      Id.minecraft("polished_blackstone_button"));

  public SignalArrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone_torch"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().reachByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    BlockRef hit = struck(e.hitBlock(), e.hitFace());
    ProjectileRef arrow = e.projectile();
    if (hit == null || arrow == null || !(arrow.shooter() instanceof PlayerRef player)
        || !arrow.type().path().contains("arrow")) {
      return;
    }
    int level = getActiveLevel(player);
    double reach = byLevel(getConfig().reachByLevel, level);
    if (level <= 0 || !hit.world().uid().equals(player.world().uid())
        || hit.center().distanceSquared(player.location()) > reach * reach || !XpProvenance.wasPlaced(hit)) {
      return;
    }
    fire(player, null, hit.center(), false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef hit = context(BlockRef.class);
    ArchitectWirelessRedstone wireless = ArchitectBuilds.find(ArchitectWirelessRedstone.ID, ArchitectWirelessRedstone.class);
    if (hit == null || wireless == null) {
      return Outcome.MISSED;
    }
    wireless.pulseAt(use.player(), hit, mountFace(hit.state()), hit.center().position());
    return Outcome.INSTANT;
  }

  /** The lever or button hanging on the struck face. It has no collision, so an arrow flies through it into its support. */
  private static @Nullable BlockRef struck(@Nullable BlockRef support, @Nullable BlockFace face) {
    if (support == null || face == null) {
      return null;
    }
    BlockRef component = support.relative(face);
    return COMPONENTS.contains(component.type()) && mountFace(component.state()) == face ? component : null;
  }

  /** The side of the supporting block the lever or button sits on, where a remote bound to it sends its signal. */
  private static BlockFace mountFace(BlockStateRef state) {
    String face = state.property("face");
    if ("floor".equals(face)) {
      return BlockFace.UP;
    }
    if ("ceiling".equals(face)) {
      return BlockFace.DOWN;
    }
    String facing = state.property("facing");
    return facing == null ? BlockFace.UP : BlockFace.valueOf(facing.toUpperCase(Locale.ROOT));
  }

  @ConfigDescription("An arrow hitting a lever or stone button you placed fires a Wireless Redstone pulse.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest lever or button a shot can fire at levels 1, 2 and 3, in blocks.", impact = "Higher values work machines from farther away.")
    int[] reachByLevel = {40, 64, 96};

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
