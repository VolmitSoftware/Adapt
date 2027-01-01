package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Axes leading Stealth, second ability: sneak-breaking leaves with an axe, as Leaf-Miner does, drops a curtain of
 * leaves that hides you as a Smoke Pellet cloud would, with no gunpowder spent.
 */
public final class LeafCurtain extends PairAbility<LeafCurtain.Config> {
  private static final Id OAK_LEAVES = Id.minecraft("oak_leaves");
  private static final int CURTAIN_LEAVES = 8;
  private static final Vec3 LEAF = new Vec3(0.3D, 0.3D, 0.3D);
  private final Hideout hideout = new Hideout();

  public LeafCurtain(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("azalea_leaves"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().hiddenMillisByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || !player.isSneaking() || !ItemKinds.isLeaves(e.block().type())
        || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().location(), false, e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    hideout.target(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hideout.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = (int) (byLevel(getConfig().hiddenMillisByLevel, use.level()) / 50L);
    hideout.hide(player, ticks);
    BlockBreakEvent broke = context(BlockBreakEvent.class);
    Id leaves = broke == null ? OAK_LEAVES : broke.block().type();
    FieldPort fields = FieldPort.current();
    if (fields.available() && fields.open(player.location(), FieldSpec.builder(AdaptIds.EntityStyles.FIELD, getConfig().curtainRadius)
        .shape(FieldSpec.Shape.CYLINDER, 3D)
        .lifetimeTicks(ticks)
        .owner(player)
        .blocksSight()
        .args(FxArgs.builder().id("look", AdaptIds.Cues.AXES_LEAF_CURTAIN).id("block", leaves).entity("owner", player.uuid())
            .build())
        .build()).isPresent()) {
      return Outcome.lasting(player, ticks);
    }
    curtain(player, player.location(), leaves, ticks);
    return Outcome.lasting(player, ticks);
  }

  /**
   * Without fields: leaves of the broken kind hanging on a ring round where the player stood, drifting down for the
   * hide, for players whose client draws no cues. Nothing follows the concealed player.
   */
  private void curtain(PlayerRef player, Loc center, Id leaves, int ticks) {
    DisplayRig rig = DisplayRig.open(this, center, 32D, ticks, FxKind.AESTHETIC, player, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    double radius = getConfig().curtainRadius;
    Vec3 pivot = new Vec3(0.5D, 0.5D, 0.5D);
    for (int index = 0; index < CURTAIN_LEAVES; index++) {
      double around = Math.PI * 2D * index / CURTAIN_LEAVES;
      double high = 0.6D + 2D * index / (CURTAIN_LEAVES - 1D);
      Vec3 at = new Vec3(Math.cos(around) * radius, high, Math.sin(around) * radius);
      BlockDisplayRef leaf = rig.block(leaves, DisplayRig.pinned(at, Quat.IDENTITY, LEAF, pivot), null);
      if (leaf == null) {
        continue;
      }
      Vec3 settled = new Vec3(at.x(), Math.max(LEAF.y() * 0.5D, high - 0.04D * ticks), at.z());
      Quat turn = Quat.axisAngle(0F, 1F, 0F, (float) (ticks * 0.02D + index));
      rig.later(1, () -> rig.pose(leaf, DisplayRig.pinned(settled, turn, LEAF, pivot), Math.max(1, ticks - 2)));
    }
    rig.reveal();
  }

  @ConfigDescription("Sneak-breaking leaves with an axe drops a curtain of leaves that hides you like a Smoke Pellet cloud.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you stay hidden at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to slip away.")
    long[] hiddenMillisByLevel = {4000L, 6500L, 9000L};
    @ConfigDoc(value = "Radius of the falling-leaf curtain on modded servers, in blocks.", impact = "Higher values hide you from mobs farther out.")
    double curtainRadius = 2.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{18_000L, 14_000L, 10_000L};
    }
  }
}
