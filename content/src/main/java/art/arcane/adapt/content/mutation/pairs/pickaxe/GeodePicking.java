package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Pickaxes leading Herbalism, first ability: mining an amethyst cluster, glow lichen or cave vines with a pickaxe can
 * replant it like Harvest and Replant, a small bud or a young vine where the old one stood.
 */
public final class GeodePicking extends PairAbility<GeodePicking.Config> {
  private static final Id CLUSTER = Id.minecraft("amethyst_cluster");
  private static final Id SMALL_BUD = Id.minecraft("small_amethyst_bud");
  private static final Id GLOW_LICHEN = Id.minecraft("glow_lichen");
  private static final Id CAVE_VINES = Id.minecraft("cave_vines");
  private static final Id CAVE_VINES_PLANT = Id.minecraft("cave_vines_plant");

  public GeodePicking(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_cluster"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().replantChanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (getActiveLevel(player) <= 0 || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || replant(block.state()) == null) {
      return;
    }
    fire(player, null, block.location(), Mutations.farmed(block), block.state());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockStateRef broken = context(BlockStateRef.class);
    BlockStateRef sprout = broken == null ? null : replant(broken);
    if (sprout == null || use.at() == null
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().replantChanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef spot = player.world().blockAt(use.at());
    AdaptApi.scheduler().runAt(spot.location(), () -> {
      if (spot.isAir()) {
        spot.setState(sprout, true);
        cue(spot.center(),
            new FxCue(PickaxesDeclarations.CUE_REGROW, FxArgs.builder().id("block", spot.type()).build()),
            FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.HAPPY_VILLAGER, 4, 0, 0.2D, 0, 0.2D, 0D));
      }
    }, 1L);
    return Outcome.INSTANT;
  }

  /** What grows back after {@code broken}: a small bud facing the same way, the same lichen, a young vine. */
  static @Nullable BlockStateRef replant(BlockStateRef broken) {
    Id type = broken.type();
    if (CLUSTER.equals(type)) {
      BlockStateRef bud = AdaptApi.platform().host().items().blockState(SMALL_BUD);
      String facing = broken.property("facing");
      return bud == null || facing == null ? bud : bud.with("facing", facing);
    }
    if (GLOW_LICHEN.equals(type)) {
      return broken;
    }
    if (CAVE_VINES.equals(type) || CAVE_VINES_PLANT.equals(type)) {
      BlockStateRef vine = AdaptApi.platform().host().items().blockState(CAVE_VINES);
      return vine == null ? null : vine.with("berries", "false");
    }
    return null;
  }

  @ConfigDescription("Mining amethyst clusters, glow lichen or cave vines with a pickaxe can replant them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance each cave plant replants at levels 1, 2 and 3.", impact = "Higher values keep caves growing.")
    double[] replantChanceByLevel = {0.75D, 0.9D, 1D};
  }
}
