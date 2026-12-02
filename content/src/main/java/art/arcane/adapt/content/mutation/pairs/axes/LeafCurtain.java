package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Axes leading Stealth, second ability: sneak-breaking leaves with an axe, as Leaf-Miner does, drops a curtain of
 * leaves that hides you as a Smoke Pellet cloud would, with no gunpowder spent.
 */
public final class LeafCurtain extends PairAbility<LeafCurtain.Config> {
  private final Hideout hideout = new Hideout();

  public LeafCurtain(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("azalea_leaves"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().hiddenMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || !(BindingRoute.vanilla(player, AxesDeclarations.Bindings.VEINMINE) ? player.isSneaking() : BindingRoute.down(player, AxesDeclarations.Bindings.VEINMINE)) || !ItemKinds.isLeaves(e.block().type())
        || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().location(), false);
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
    FieldPort fields = FieldPort.current();
    if (fields.available() && fields.open(player.location(), FieldSpec.builder(AdaptIds.EntityStyles.FIELD, getConfig().curtainRadius)
        .shape(FieldSpec.Shape.CYLINDER, 3D)
        .lifetimeTicks(ticks)
        .owner(player)
        .blocksSight()
        .args(FxArgs.builder().id("look", AdaptIds.Cues.AXES_LEAF_CURTAIN).id("particle", Id.adapt("leaf_fall")).build())
        .build()).isPresent()) {
      return Outcome.lasting(player, ticks);
    }
    fx(player.location().add(0D, 1D, 0D), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .dome(Particles.SPORE_BLOSSOM_AIR, 1.6D, 24)
        .sound(Sounds.BLOCK_AZALEA_LEAVES_BREAK, 0.9F, 0.8F);
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("Sneak-breaking leaves with an axe drops a curtain of leaves that hides you like a Smoke Pellet cloud.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you stay hidden at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to slip away.")
    long[] hiddenMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Radius of the falling-leaf curtain on modded servers, in blocks.", impact = "Higher values hide you from mobs farther out.")
    double curtainRadius = 2.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 12_000L};
    }
  }
}
